# FFForge

[中文](README.md) | English

A local, cross-platform compression and format conversion tool for **video, PPT, images, and audio**. Everything runs on your machine — no files are uploaded. The desktop app is built with Tauri 2 + Rust, and Android uses native Kotlin + Jetpack Compose + FFmpegKit.

## Supported formats

| Type | Input | Output |
| --- | --- | --- |
| Video | mp4 / mov / mkv / avi / webm / flv / wmv / m4v / ts / mpg / mpeg / mts / m2ts / vob / 3gp / 3g2 / rm / rmvb / ogv / asf / f4v / divx / mxf / dv / m2v / mpv / mpe | mp4 (H.264 + AAC, faststart) |
| PPT | pptx / pptm | Keeps the original structure; recompresses only images, video, and audio under `ppt/media/` |
| Image | jpg / jpeg / jfif / png / webp / bmp / tif / tiff / avif / ico / apng / psd / gif | PNG with alpha stays PNG, WebP stays WebP, GIF stays GIF (animation preserved); everything else becomes JPG |
| Audio | mp3 / wav / flac / m4a / aac / ogg / opus / wma / aiff / aif / amr / ape / wv / mka / caf / alac / m4b / m4r / oga | mp3 stays mp3; everything else becomes m4a (AAC) |

Unsupported: legacy `.ppt` (save it as `.pptx` first). GIFs are scaled according to the selected level, re-encoded, and keep their animation.

## Compression levels

| Level | Video CRF / max resolution | Audio bitrate | Image quality / max edge |
| --- | --- | --- | --- |
| Light | 20 / 3840 | 160k | JPEG q=2 / 2560 |
| Standard (default) | 26 / 1920 | 128k | JPEG q=4 / 1920 |
| Strong | 30 / 1280 | 96k | JPEG q=7 / 1280 |

- Output files are written next to the original as `name_compressed.ext`; name collisions get a numeric suffix, and the original is **never overwritten**.
- If the result is not smaller, the output is deleted and you'll see "Already near optimal, original kept".
- PPTX embedded media is compared item by item; only smaller replacements are kept, so the PPT never grows.
- Up to 2 files are processed at a time.

## Format conversion

Switch between **Compress / Convert** in the top bar. In Convert mode, pick a target format per file; files of the same type apply it in bulk:

- Video → mp4 / mkv / webm / gif / mp3
- Image → jpg / png / webp / gif
- Audio → mp3 / m4a / flac / wav / ogg

Output files are named `name_converted.ext` and never overwrite the original. PPT files cannot be converted.

## Language & appearance

- **Language**: switch between 中文 and English with the top-bar button on desktop and Android. Chinese is the default, and the choice is remembered locally.
- **Theme**: cycle through Auto → Light → Dark with the top-bar button on desktop and Android. Auto follows system light/dark changes in real time, and the choice is remembered locally.

## In-app updates

The app checks for updates on startup (click "Close" on the update prompt to disable automatic checks) or manually via the Update button in the top bar. When a new version is found, it downloads silently in the background and shows progress in the bottom-right corner. After download and signature verification, choose "Update now" (install and restart) or "Later".

## Dependencies

The app uses an external `ffmpeg` (needed for image, video, audio, and PPTX embedded media).

- **Full** packages include ffmpeg and work out of the box.
- **Slim** packages do not include ffmpeg and need it installed on the system or found via the lookup order below.

Lookup order:

1. Executables pointed to by `FFFORGE_FFMPEG` (and `FFFORGE_FFPROBE`)
2. Bundled resources directory (ffmpeg inside the full package)
3. Next to the app executable / `bin/` / `resources/` / `resources/bin/`
4. macOS: `Contents/Resources/`, `Contents/Resources/bin/`
5. System `PATH`

Per platform:

- **Linux**: `sudo dnf install ffmpeg` or `sudo apt install ffmpeg` (needs a full ffmpeg build with libx264).
- **macOS**: `brew install ffmpeg`, or place `ffmpeg` in `FFForge.app/Contents/Resources/`.
- **Windows**: place `ffmpeg.exe` (and `ffprobe.exe`) next to `FFForge.exe` or add them to PATH.

## Download

GitHub Releases provides packages for each platform, in two variants:

- **Full** (filename contains `full`): bundles a static ffmpeg and works out of the box.
- **Slim** (filename contains `slim`): no bundled ffmpeg; requires a system ffmpeg or `FFFORGE_FFMPEG`.

Platform coverage: Linux x64 (deb / rpm / AppImage), Windows x64 (setup.exe / portable.zip), Android (arm64-v8a, apk).

Android bundles FFmpeg (`dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl:8.1.9`),
saves outputs to the system `Downloads/FFForge` folder, runs compression in a
foreground service, and can be cancelled at any time. APKs use a debug signing
key, so updates with a different signature require uninstalling the old version
first. Android 7.0 (API 24) or newer is required; `arm64-v8a` covers almost all
phones.

## Development & build

### Desktop

```bash
# Frontend dependencies
npm install

# Development mode
npm run tauri dev

# Release build (Linux can add --bundles deb to build a deb only)
npm run tauri build
```

Linux dependencies (Fedora):

```bash
sudo dnf install gcc-c++ webkit2gtk4.1-devel gtk3-devel librsvg2-devel libappindicator-gtk3-devel
```

Rust toolchain: `rustup` (stable).

Other platforms need the matching Tauri prerequisites:

- macOS: Xcode Command Line Tools
- Windows: MSVC build tools + WebView2 Runtime

### Android

```bash
cd android
./gradlew :app:assembleRelease
```

Requires JDK 17+, Android SDK 35, and build-tools 35.0.0 (set `JAVA_HOME` and
`ANDROID_HOME`). Output is in `app/build/outputs/apk/release/`, producing
`app-arm64-v8a-release.apk`.

## Testing

```bash
cd src-tauri
cargo test --lib

cd ../android
./gradlew :app:testDebugUnitTest
```

Desktop tests generate sample media with the local ffmpeg and exercise real video, audio, image, and PPTX compression. Android unit tests cover file type detection, size/saving formatting, and PPTX repacking.

## Project structure

```text
src/                     Desktop frontend static page (index.html / styles.css / main.js, no bundler)
src/fonts/               Bundled IBM Plex Sans / Mono fonts (SIL OFL 1.1, see OFL.txt)
src-tauri/
  src/lib.rs             Desktop compression engine and Tauri commands (check_env / inspect_files / compress_file / reveal)
  src/main.rs            Desktop entry point
  tauri.conf.json        Window and bundling config
  capabilities/          Permission declarations (dialog file open)
  icons/                 Platform icons (generated from app-icon.png via `npx tauri icon`)
android/                 Native Android project (Kotlin + Compose + FFmpegKit)
  app/src/main/java/com/taohua/ffforge/
    core/                Compression engine, PPTX repacking, SAF/MediaStore saving, queue manager
    service/             Foreground compression service and notifications
    ui/                  Theme and Compose UI
.github/workflows/       GitHub Actions release pipeline (release.yml)
app-icon.png             App icon source
```

## Changelog

See [CHANGELOG.md](CHANGELOG.md).

## License

[GPL-3.0-or-later](LICENSE)

## Known limitations

- PPTX only compresses embedded media and leaves slide XML / layout / animations untouched; password-protected or corrupt PPTX files fail with an error.
- Image transcoding depends on ffmpeg's mjpeg / png / webp encoders.
- No GPU hardware encoding: libx264 CPU encoding is used everywhere for maximum compatibility, at the cost of speed.
