use serde::Serialize;
use std::fs;
use tauri::Manager;
use std::io::{self, Read, Write};
use std::path::{Path, PathBuf};
use std::process::Command;
use zip::write::SimpleFileOptions;
use zip::{CompressionMethod, ZipArchive, ZipWriter};

const VIDEO_EXTS: &[&str] = &[
    "mp4", "mov", "mkv", "avi", "webm", "flv", "wmv", "m4v", "ts", "mpg",
    "mpeg", "mts", "m2ts", "vob", "3gp", "3g2", "rm", "rmvb", "ogv", "asf",
    "f4v", "divx", "mxf", "dv", "m2v", "mpv", "mpe",
];
const IMAGE_EXTS: &[&str] = &[
    "jpg", "jpeg", "png", "webp", "bmp", "tif", "tiff", "jfif", "avif", "ico",
    "apng", "psd", "gif",
];
const AUDIO_EXTS: &[&str] = &[
    "mp3", "wav", "flac", "m4a", "aac", "ogg", "opus", "wma", "aiff", "aif",
    "amr", "ape", "wv", "mka", "caf", "alac", "m4b", "m4r", "oga",
];

#[derive(Serialize)]
pub struct EnvInfo {
    ffmpeg: bool,
    ffmpeg_path: String,
    version: String,
}

#[derive(Serialize, Clone)]
pub struct FileMeta {
    path: String,
    name: String,
    size: u64,
    kind: String,
    message: String,
}

#[derive(Serialize, Debug)]
pub struct CompressResult {
    path: String,
    output: String,
    before: u64,
    after: u64,
    ok: bool,
    message: String,
}

struct Level {
    video_crf: u32,
    video_preset: &'static str,
    video_max: u32,
    audio_bitrate: &'static str,
    jpeg_q: &'static str,
    img_max: u32,
    webp_q: &'static str,
}

fn level_of(name: &str) -> Level {
    match name {
        "light" => Level {
            video_crf: 20,
            video_preset: "medium",
            video_max: 3840,
            audio_bitrate: "160k",
            jpeg_q: "2",
            img_max: 2560,
            webp_q: "85",
        },
        "strong" => Level {
            video_crf: 30,
            video_preset: "medium",
            video_max: 1280,
            audio_bitrate: "96k",
            jpeg_q: "7",
            img_max: 1280,
            webp_q: "60",
        },
        _ => Level {
            video_crf: 26,
            video_preset: "medium",
            video_max: 1920,
            audio_bitrate: "128k",
            jpeg_q: "4",
            img_max: 1920,
            webp_q: "75",
        },
    }
}

fn ext_of(path: &Path) -> String {
    path.extension()
        .and_then(|e| e.to_str())
        .unwrap_or("")
        .to_ascii_lowercase()
}

fn kind_of(path: &Path) -> &'static str {
    let ext = ext_of(path);
    if VIDEO_EXTS.contains(&ext.as_str()) {
        "video"
    } else if IMAGE_EXTS.contains(&ext.as_str()) {
        "image"
    } else if AUDIO_EXTS.contains(&ext.as_str()) {
        "audio"
    } else if ext == "pptx" || ext == "pptm" {
        "pptx"
    } else {
        "unsupported"
    }
}

fn unsupported_msg(path: &Path) -> String {
    let ext = ext_of(path);
    match ext.as_str() {
        "ppt" => "旧版 .ppt 不支持，请先用 PowerPoint/WPS 另存为 .pptx".to_string(),
        "" => "无法识别文件类型".to_string(),
        other => format!("暂不支持的文件类型：.{other}"),
    }
}

fn find_bin(name: &str) -> Option<PathBuf> {
    find_bin_with(name, None)
}

fn find_bin_with(name: &str, resource_dir: Option<&Path>) -> Option<PathBuf> {
    let file_name = if cfg!(windows) {
        format!("{name}.exe")
    } else {
        name.to_string()
    };

    if let Ok(env_path) = std::env::var(format!("FFFORGE_{}", name.to_uppercase())) {
        let p = PathBuf::from(env_path);
        if p.is_file() {
            return Some(p);
        }
    }

    if let Some(dir) = resource_dir {
        for cand in [dir.join(&file_name), dir.join("bin").join(&file_name)] {
            if cand.is_file() {
                return Some(cand);
            }
        }
    }

    if let Ok(exe_path) = std::env::current_exe() {
        if let Some(dir) = exe_path.parent() {
            let candidates = [
                dir.join(&file_name),
                dir.join("bin").join(&file_name),
                dir.join("resources").join(&file_name),
                dir.join("resources").join("bin").join(&file_name),
            ];
            for cand in candidates {
                if cand.is_file() {
                    return Some(cand);
                }
            }
            // macOS: Contents/MacOS/app -> Contents/Resources
            if let Some(contents) = dir.parent() {
                for cand in [
                    contents.join("Resources").join(&file_name),
                    contents.join("Resources").join("bin").join(&file_name),
                ] {
                    if cand.is_file() {
                        return Some(cand);
                    }
                }
            }
        }
    }

    let path_var = std::env::var_os("PATH")?;
    for dir in std::env::split_paths(&path_var) {
        let cand = dir.join(&file_name);
        if cand.is_file() {
            return Some(cand);
        }
    }
    None
}

fn output_path(input: &Path, ext_override: Option<&str>) -> PathBuf {
    let dir = input.parent().unwrap_or_else(|| Path::new("."));
    let stem = input
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("output");
    let ext = ext_override
        .map(|s| s.to_string())
        .unwrap_or_else(|| ext_of(input));
    let mut cand = dir.join(format!("{stem}_compressed.{ext}"));
    let mut n = 2u32;
    while cand.exists() {
        cand = dir.join(format!("{stem}_compressed{n}.{ext}"));
        n += 1;
    }
    cand
}

fn run_ffmpeg(ffmpeg: &Path, args: &[String]) -> Result<(), String> {
    let out = Command::new(ffmpeg)
        .args(args)
        .output()
        .map_err(|e| format!("无法启动 ffmpeg: {e}"))?;
    if out.status.success() {
        return Ok(());
    }
    let stderr = String::from_utf8_lossy(&out.stderr);
    let tail: Vec<&str> = stderr
        .lines()
        .filter(|l| !l.trim().is_empty())
        .rev()
        .take(3)
        .collect();
    Err(format!(
        "ffmpeg 处理失败: {}",
        tail.into_iter().rev().collect::<Vec<_>>().join(" | ")
    ))
}

fn base_args(input: &Path) -> Vec<String> {
    vec![
        "-y".into(),
        "-hide_banner".into(),
        "-loglevel".into(),
        "error".into(),
        "-i".into(),
        input.to_string_lossy().into(),
    ]
}

fn scale_filter(max_dim: u32, ensure_even: bool) -> String {
    let mut f = format!(
        "scale='min({m},iw)':'min({m},ih)':force_original_aspect_ratio=decrease",
        m = max_dim
    );
    if ensure_even {
        f.push_str(":force_divisible_by=2");
    }
    f
}

fn run_video(ffmpeg: &Path, input: &Path, output: &Path, lv: &Level, container: &str) -> Result<(), String> {
    let mut args = base_args(input);
    args.extend([
        "-map".into(),
        "0:v:0".into(),
        "-map".into(),
        "0:a?".into(),
        "-sn".into(),
        "-dn".into(),
    ]);
    if lv.video_max < 3840 {
        args.extend(["-vf".into(), scale_filter(lv.video_max, true)]);
    }
    args.extend([
        "-c:v".into(),
        "libx264".into(),
        "-preset".into(),
        lv.video_preset.into(),
        "-crf".into(),
        lv.video_crf.to_string(),
        "-pix_fmt".into(),
        "yuv420p".into(),
        "-c:a".into(),
        "aac".into(),
        "-b:a".into(),
        lv.audio_bitrate.into(),
        "-movflags".into(),
        "+faststart".into(),
        "-f".into(),
        container.into(),
        output.to_string_lossy().into(),
    ]);
    run_ffmpeg(ffmpeg, &args)
}

fn run_audio(ffmpeg: &Path, input: &Path, output: &Path, lv: &Level, mode: &str) -> Result<(), String> {
    let mut args = base_args(input);
    args.extend(["-vn".into()]);
    match mode {
        "mp3" => args.extend([
            "-c:a".into(),
            "libmp3lame".into(),
            "-b:a".into(),
            lv.audio_bitrate.into(),
            "-f".into(),
            "mp3".into(),
        ]),
        _ => args.extend([
            "-c:a".into(),
            "aac".into(),
            "-b:a".into(),
            lv.audio_bitrate.into(),
            "-movflags".into(),
            "+faststart".into(),
            "-f".into(),
            "ipod".into(),
        ]),
    }
    args.push(output.to_string_lossy().into());
    run_ffmpeg(ffmpeg, &args)
}

fn has_alpha(ffprobe: Option<&Path>, input: &Path) -> bool {
    let Some(fp) = ffprobe else {
        return true;
    };
    let out = Command::new(fp)
        .args([
            "-v",
            "error",
            "-select_streams",
            "v:0",
            "-show_entries",
            "stream=pix_fmt",
            "-of",
            "csv=p=0",
        ])
        .arg(input)
        .output();
    match out {
        Ok(o) if o.status.success() => {
            let s = String::from_utf8_lossy(&o.stdout).to_lowercase();
            let s = s.trim();
            s.contains("rgba")
                || s.contains("argb")
                || s.contains("bgra")
                || s.contains("abgr")
                || s.contains("ya8")
                || s.contains("ya16")
                || s.contains("gbrap")
                || s.contains("pal8")
        }
        _ => true,
    }
}

fn run_image_jpeg(ffmpeg: &Path, input: &Path, output: &Path, lv: &Level, max_dim: u32) -> Result<(), String> {
    let mut args = base_args(input);
    args.extend([
        "-frames:v".into(),
        "1".into(),
        "-vf".into(),
        scale_filter(max_dim, false),
        "-q:v".into(),
        lv.jpeg_q.into(),
        "-f".into(),
        "mjpeg".into(),
        output.to_string_lossy().into(),
    ]);
    run_ffmpeg(ffmpeg, &args)
}

fn run_image_png(ffmpeg: &Path, input: &Path, output: &Path, max_dim: u32) -> Result<(), String> {
    let mut args = base_args(input);
    args.extend([
        "-frames:v".into(),
        "1".into(),
        "-vf".into(),
        scale_filter(max_dim, false),
        "-update".into(),
        "1".into(),
        output.to_string_lossy().into(),
    ]);
    run_ffmpeg(ffmpeg, &args)
}

fn run_image_webp(ffmpeg: &Path, input: &Path, output: &Path, lv: &Level, max_dim: u32) -> Result<(), String> {
    let mut args = base_args(input);
    args.extend([
        "-frames:v".into(),
        "1".into(),
        "-vf".into(),
        scale_filter(max_dim, false),
        "-c:v".into(),
        "libwebp".into(),
        "-quality".into(),
        lv.webp_q.into(),
        "-f".into(),
        "webp".into(),
        output.to_string_lossy().into(),
    ]);
    run_ffmpeg(ffmpeg, &args)
}

fn run_image_gif(
    ffmpeg: &Path,
    input: &Path,
    output: &Path,
    max_dim: u32,
) -> Result<(), String> {
    let scale = scale_filter(max_dim, false);
    let filter = format!(
        "{scale},split[s0][s1];[s0]palettegen=max_colors=256[p];\
         [s1][p]paletteuse=dither=bayer:bayer_scale=3"
    );
    let mut args = base_args(input);
    args.extend([
        "-vf".into(),
        filter,
        "-loop".into(),
        "0".into(),
        "-f".into(),
        "gif".into(),
        output.to_string_lossy().into(),
    ]);
    run_ffmpeg(ffmpeg, &args)
}

fn compress_image(
    ffmpeg: &Path,
    ffprobe: Option<&Path>,
    input: &Path,
    lv: &Level,
) -> Result<(PathBuf, String), String> {
    let ext = ext_of(input);
    let (out_ext, msg) = match ext.as_str() {
        "jpg" | "jpeg" | "jfif" => ("jpg", "图片已压缩"),
        "png" => {
            if has_alpha(ffprobe, input) {
                ("png", "PNG 已压缩")
            } else {
                ("jpg", "PNG 已转为 JPG")
            }
        }
        "webp" => ("webp", "图片已压缩"),
        "gif" => ("gif", "GIF 已压缩"),
        "bmp" | "tif" | "tiff" | "avif" | "ico" | "apng" | "psd" => {
            ("jpg", "图片已转为 JPG")
        }
        _ => return Err(unsupported_msg(input)),
    };
    let out = output_path(input, Some(out_ext));
    match out_ext {
        "jpg" => run_image_jpeg(ffmpeg, input, &out, lv, lv.img_max)?,
        "png" => run_image_png(ffmpeg, input, &out, lv.img_max)?,
        "webp" => run_image_webp(ffmpeg, input, &out, lv, lv.img_max)?,
        "gif" => run_image_gif(ffmpeg, input, &out, lv.img_max)?,
        _ => unreachable!(),
    }
    Ok((out, msg.to_string()))
}

fn compress_pptx(
    ffmpeg: &Path,
    input: &Path,
    output: &Path,
    lv: &Level,
) -> Result<String, String> {
    let tmp = std::env::temp_dir().join(format!(
        "ffforge-{}-{}",
        std::process::id(),
        std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0)
    ));
    fs::create_dir_all(&tmp).map_err(|e| format!("创建临时目录失败: {e}"))?;

    let result = (|| -> Result<String, String> {
        let file = fs::File::open(input).map_err(|e| e.to_string())?;
        let mut archive =
            ZipArchive::new(file).map_err(|e| format!("无法读取 PPTX（不是有效的压缩包）: {e}"))?;
        let out_file = fs::File::create(output).map_err(|e| e.to_string())?;
        let mut writer = ZipWriter::new(out_file);
        let xml_opts = SimpleFileOptions::default()
            .compression_method(CompressionMethod::Deflated)
            .compression_level(Some(6));
        let media_opts = xml_opts;

        let mut changed = 0usize;
        let mut media_total = 0usize;

        for i in 0..archive.len() {
            let mut entry = archive.by_index(i).map_err(|e| e.to_string())?;
            let name = entry.name().to_string();
            if entry.is_dir() {
                writer
                    .add_directory(name, xml_opts)
                    .map_err(|e| e.to_string())?;
                continue;
            }

            let ext = ext_of(Path::new(&name));
            let is_media = name.starts_with("ppt/media/");
            let compressible = is_media
                && matches!(
                    ext.as_str(),
                    "jpg" | "jpeg" | "png" | "mp4" | "mov" | "m4v" | "mp3" | "m4a"
                );

            if !compressible {
                writer
                    .start_file(&name, xml_opts)
                    .map_err(|e| e.to_string())?;
                io::copy(&mut entry, &mut writer).map_err(|e| e.to_string())?;
                continue;
            }

            media_total += 1;
            let baseline = (entry.compressed_size() as usize).min(entry.size() as usize);
            let mut original = Vec::new();
            entry
                .read_to_end(&mut original)
                .map_err(|e| format!("读取 PPT 内嵌媒体失败（{name}）: {e}"))?;

            let in_tmp = tmp.join(format!("in_{i}.{ext}"));
            let out_tmp = tmp.join(format!("out_{i}.{ext}"));
            fs::write(&in_tmp, &original).map_err(|e| e.to_string())?;

            let ok = match ext.as_str() {
                "jpg" | "jpeg" => run_image_jpeg(ffmpeg, &in_tmp, &out_tmp, lv, lv.img_max),
                "png" => run_image_png(ffmpeg, &in_tmp, &out_tmp, lv.img_max),
                "mp4" | "mov" | "m4v" => run_video(ffmpeg, &in_tmp, &out_tmp, lv, &ext),
                "mp3" => run_audio(ffmpeg, &in_tmp, &out_tmp, lv, "mp3"),
                "m4a" => run_audio(ffmpeg, &in_tmp, &out_tmp, lv, "m4a"),
                _ => Ok(()),
            };

            let use_new = ok.is_ok()
                && fs::metadata(&out_tmp)
                    .map(|m| m.len() < baseline as u64)
                    .unwrap_or(false);

            if use_new {
                let data = fs::read(&out_tmp).map_err(|e| e.to_string())?;
                changed += 1;
                writer
                    .start_file(&name, media_opts)
                    .map_err(|e| e.to_string())?;
                writer.write_all(&data).map_err(|e| e.to_string())?;
            } else {
                writer
                    .start_file(&name, media_opts)
                    .map_err(|e| e.to_string())?;
                writer.write_all(&original).map_err(|e| e.to_string())?;
            }
        }

        writer.finish().map_err(|e| e.to_string())?;
        Ok(format!(
            "PPT 内嵌媒体已压缩（{changed}/{media_total} 项变小）"
        ))
    })();

    let _ = fs::remove_dir_all(&tmp);
    result
}

fn compress_blocking(
    input: String,
    level_name: &str,
    resource_dir: Option<PathBuf>,
) -> Result<CompressResult, String> {
    let in_path = PathBuf::from(&input);
    if !in_path.is_file() {
        return Err("文件不存在".into());
    }
    let before = fs::metadata(&in_path).map_err(|e| e.to_string())?.len();
    let kind = kind_of(&in_path);
    if kind == "unsupported" {
        return Err(unsupported_msg(&in_path));
    }

    let lv = level_of(level_name);
    let ffmpeg = find_bin_with("ffmpeg", resource_dir.as_deref())
        .ok_or("未找到 ffmpeg：请先安装 ffmpeg，或把它放到应用同目录 / PATH 中")?;
    let ffprobe = find_bin_with("ffprobe", resource_dir.as_deref());

    let (out_path, msg) = match kind {
        "video" => {
            let out = output_path(&in_path, Some("mp4"));
            run_video(&ffmpeg, &in_path, &out, &lv, "mp4")?;
            (out, "视频已压缩为 MP4".to_string())
        }
        "image" => compress_image(&ffmpeg, ffprobe.as_deref(), &in_path, &lv)?,
        "audio" => {
            let ext = ext_of(&in_path);
            if ext == "mp3" {
                let out = output_path(&in_path, Some("mp3"));
                run_audio(&ffmpeg, &in_path, &out, &lv, "mp3")?;
                (out, "音频已压缩".to_string())
            } else {
                let out = output_path(&in_path, Some("m4a"));
                run_audio(&ffmpeg, &in_path, &out, &lv, "m4a")?;
                (out, "音频已转为 M4A".to_string())
            }
        }
        "pptx" => {
            let out = output_path(&in_path, None);
            let msg = compress_pptx(&ffmpeg, &in_path, &out, &lv)?;
            (out, msg)
        }
        _ => unreachable!(),
    };

    let after = fs::metadata(&out_path).map(|m| m.len()).unwrap_or(0);
    if after == 0 || after >= before {
        let _ = fs::remove_file(&out_path);
        return Ok(CompressResult {
            path: input,
            output: String::new(),
            before,
            after: before,
            ok: true,
            message: "已接近最优，保留原文件".into(),
        });
    }

    Ok(CompressResult {
        path: input,
        output: out_path.to_string_lossy().to_string(),
        before,
        after,
        ok: true,
        message: msg,
    })
}

#[tauri::command]
fn check_env(app: tauri::AppHandle) -> EnvInfo {
    let resource_dir = app.path().resource_dir().ok();
    match find_bin_with("ffmpeg", resource_dir.as_deref()) {
        Some(p) => {
            let version = Command::new(&p)
                .arg("-version")
                .output()
                .ok()
                .map(|o| {
                    String::from_utf8_lossy(&o.stdout)
                        .lines()
                        .next()
                        .unwrap_or("")
                        .to_string()
                })
                .unwrap_or_default();
            EnvInfo {
                ffmpeg: true,
                ffmpeg_path: p.to_string_lossy().to_string(),
                version,
            }
        }
        None => EnvInfo {
            ffmpeg: false,
            ffmpeg_path: String::new(),
            version: String::new(),
        },
    }
}

#[tauri::command]
fn inspect_files(paths: Vec<String>) -> Vec<FileMeta> {
    paths
        .into_iter()
        .map(|p| {
            let path = PathBuf::from(&p);
            let name = path
                .file_name()
                .and_then(|s| s.to_str())
                .unwrap_or("未知文件")
                .to_string();
            let size = fs::metadata(&path).map(|m| m.len()).unwrap_or(0);
            let kind = kind_of(&path);
            let message = if kind == "unsupported" {
                unsupported_msg(&path)
            } else if !path.is_file() {
                "文件不存在或不是普通文件".to_string()
            } else {
                String::new()
            };
            FileMeta {
                path: p,
                name,
                size,
                kind: kind.to_string(),
                message,
            }
        })
        .collect()
}

#[tauri::command]
async fn compress_file(
    app: tauri::AppHandle,
    input: String,
    level: String,
) -> Result<CompressResult, String> {
    let resource_dir = app.path().resource_dir().ok();
    tauri::async_runtime::spawn_blocking(move || compress_blocking(input, &level, resource_dir))
        .await
        .map_err(|e| format!("任务执行异常: {e}"))?
}

#[tauri::command]
fn reveal(path: String) -> Result<(), String> {
    let p = PathBuf::from(&path);
    let target = if p.is_dir() {
        p
    } else {
        p.parent().map(|d| d.to_path_buf()).unwrap_or(p)
    };

    #[cfg(target_os = "windows")]
    let mut cmd = {
        let mut c = Command::new("explorer");
        c.arg(&target);
        c
    };
    #[cfg(target_os = "macos")]
    let mut cmd = {
        let mut c = Command::new("open");
        c.arg(&target);
        c
    };
    #[cfg(all(unix, not(target_os = "macos")))]
    let mut cmd = {
        let mut c = Command::new("xdg-open");
        c.arg(&target);
        c
    };

    cmd.spawn().map_err(|e| e.to_string())?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn ffmpeg() -> PathBuf {
        find_bin("ffmpeg").expect("ffmpeg must be installed for tests")
    }

    fn temp_dir(tag: &str) -> PathBuf {
        let dir = std::env::temp_dir().join(format!(
            "ffforge-test-{tag}-{}-{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap()
                .as_nanos()
        ));
        fs::create_dir_all(&dir).unwrap();
        dir
    }

    #[test]
    fn bundled_ffmpeg_is_found_in_resource_dir() {
        let dir = temp_dir("resource");
        let exe_name = if cfg!(windows) {
            "ffmpeg.exe"
        } else {
            "ffmpeg"
        };
        let bin = dir.join(exe_name);
        fs::write(&bin, b"stub").unwrap();
        assert_eq!(find_bin_with("ffmpeg", Some(&dir)), Some(bin));
        let _ = fs::remove_dir_all(&dir);
    }

    fn run(args: &[&str]) {
        let status = Command::new(ffmpeg()).args(args).output().unwrap();
        assert!(status.status.success(), "{status:?}");
    }

    #[test]
    fn image_jpeg_shrinks() {
        let dir = temp_dir("img");
        let input = dir.join("big.jpg");
        run(&[
            "-y", "-loglevel", "error", "-f", "lavfi", "-i", "testsrc=size=2400x1600",
            "-frames:v", "1", "-q:v", "1", input.to_str().unwrap(),
        ]);
        let ff = ffmpeg();
        let out = output_path(&input, Some("jpg"));
        run_image_jpeg(&ff, &input, &out, &level_of("standard"), level_of("standard").img_max).unwrap();
        let before = fs::metadata(&input).unwrap().len();
        let after = fs::metadata(&out).unwrap().len();
        assert!(after < before, "expected {after} < {before}");
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn animated_gif_shrinks() {
        let dir = temp_dir("gif");
        let input = dir.join("anim.gif");
        run(&[
            "-y", "-loglevel", "error", "-f", "lavfi", "-i",
            "testsrc=size=1600x1200:duration=1:rate=5",
            input.to_str().unwrap(),
        ]);
        let ff = ffmpeg();
        let out = output_path(&input, Some("gif"));
        run_image_gif(&ff, &input, &out, 400).unwrap();
        let before = fs::metadata(&input).unwrap().len();
        let after = fs::metadata(&out).unwrap().len();
        assert!(after < before, "expected {after} < {before}");
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn common_formats_are_recognized() {
        for ext in [
            "mts", "m2ts", "vob", "3gp", "rmvb", "ogv", "asf", "f4v", "mxf",
        ] {
            let p = PathBuf::from(format!("x.{ext}"));
            assert_eq!(kind_of(&p), "video", "{ext}");
        }
        for ext in ["gif", "jfif", "avif", "ico", "apng", "psd"] {
            let p = PathBuf::from(format!("x.{ext}"));
            assert_eq!(kind_of(&p), "image", "{ext}");
        }
        for ext in ["aiff", "amr", "ape", "wv", "mka", "caf", "m4b", "oga"] {
            let p = PathBuf::from(format!("x.{ext}"));
            assert_eq!(kind_of(&p), "audio", "{ext}");
        }
        assert_eq!(kind_of(Path::new("x.ppt")), "unsupported");
    }

    #[test]
    fn audio_wav_becomes_m4a() {
        let dir = temp_dir("audio");
        let input = dir.join("tone.wav");
        run(&[
            "-y", "-loglevel", "error", "-f", "lavfi", "-i", "sine=frequency=440:duration=2",
            input.to_str().unwrap(),
        ]);
        let ff = ffmpeg();
        let out = output_path(&input, Some("m4a"));
        run_audio(&ff, &input, &out, &level_of("standard"), "m4a").unwrap();
        let before = fs::metadata(&input).unwrap().len();
        let after = fs::metadata(&out).unwrap().len();
        assert!(after < before, "expected {after} < {before}");
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn video_mp4_shrinks() {
        let dir = temp_dir("video");
        let input = dir.join("clip.mp4");
        run(&[
            "-y", "-loglevel", "error", "-f", "lavfi", "-i", "testsrc=duration=1:size=1280x720:rate=24",
            "-f", "lavfi", "-i", "sine=frequency=440:duration=1", "-c:v", "libx264", "-crf", "10",
            "-c:a", "aac", "-shortest", input.to_str().unwrap(),
        ]);
        let ff = ffmpeg();
        let out = output_path(&input, Some("mp4"));
        run_video(&ff, &input, &out, &level_of("strong"), "mp4").unwrap();
        let before = fs::metadata(&input).unwrap().len();
        let after = fs::metadata(&out).unwrap().len();
        assert!(after < before, "expected {after} < {before}");
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn pptx_inner_media_shrinks() {
        let dir = temp_dir("pptx");
        let jpg = dir.join("image1.jpg");
        run(&[
            "-y", "-loglevel", "error", "-f", "lavfi", "-i",
            "nullsrc=s=1200x800,geq=lum='random(1)*255':cb=128:cr=128",
            "-frames:v", "1", "-q:v", "1", jpg.to_str().unwrap(),
        ]);
        let input = dir.join("deck.pptx");
        {
            let f = fs::File::create(&input).unwrap();
            let mut w = ZipWriter::new(f);
            let opts = SimpleFileOptions::default();
            w.start_file("[Content_Types].xml", opts).unwrap();
            w.write_all(b"<Types/>").unwrap();
            w.start_file("ppt/media/image1.jpg", opts).unwrap();
            w.write_all(&fs::read(&jpg).unwrap()).unwrap();
            w.start_file("ppt/slides/slide1.xml", opts).unwrap();
            w.write_all(b"<p:sld/>").unwrap();
            w.finish().unwrap();
        }
        let ff = ffmpeg();
        let out = output_path(&input, None);
        let msg = compress_pptx(&ff, &input, &out, &level_of("standard")).unwrap();
        let before = fs::metadata(&input).unwrap().len();
        let after = fs::metadata(&out).unwrap().len();
        assert!(after < before, "expected {after} < {before} ({msg})");
        let mut check = ZipArchive::new(fs::File::open(&out).unwrap()).unwrap();
        let mut names: Vec<String> = (0..check.len())
            .map(|i| check.by_index(i).unwrap().name().to_string())
            .collect();
        names.sort();
        assert_eq!(names, ["[Content_Types].xml", "ppt/media/image1.jpg", "ppt/slides/slide1.xml"]);
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn full_pipeline_rejects_legacy_ppt() {
        let dir = temp_dir("ppt-legacy");
        let input = dir.join("old.ppt");
        fs::write(&input, b"not a zip").unwrap();
        let err =
            compress_blocking(input.to_string_lossy().to_string(), "standard", None).unwrap_err();
        assert!(err.contains("pptx") || err.contains(".ppt"), "unexpected: {err}");
        let _ = fs::remove_dir_all(&dir);
    }
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_dialog::init())
        .invoke_handler(tauri::generate_handler![
            check_env,
            inspect_files,
            compress_file,
            reveal
        ])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
