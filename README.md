# FFForge

[English](README_EN.md) | 中文

一个本地运行的跨平台压缩与格式转换工具，用来压缩、转换**视频、PPT、图片、音频**。所有处理都在本机完成，不上传任何文件。桌面端使用 Tauri 2 + Rust，Android 端使用原生 Kotlin + Jetpack Compose + FFmpegKit。

## 支持格式

| 类型 | 输入 | 输出 |
| --- | --- | --- |
| 视频 | mp4 / mov / mkv / avi / webm / flv / wmv / m4v / ts / mpg / mpeg / mts / m2ts / vob / 3gp / 3g2 / rm / rmvb / ogv / asf / f4v / divx / mxf / dv / m2v / mpv / mpe | mp4（H.264 + AAC，faststart） |
| PPT | pptx / pptm | 原地保留结构，只重压 `ppt/media/` 里的图片、视频、音频 |
| 图片 | jpg / jpeg / jfif / png / webp / bmp / tif / tiff / avif / ico / apng / psd / gif | 带透明通道的 PNG 保留 PNG，WebP 输出 WebP，GIF 输出 GIF（保留动画），其余转 JPG |
| 音频 | mp3 / wav / flac / m4a / aac / ogg / opus / wma / aiff / aif / amr / ape / wv / mka / caf / alac / m4b / m4r / oga | mp3 输出 mp3，其余输出 m4a（AAC） |

不支持：旧版 `.ppt`（请先另存为 `.pptx`）；GIF 会按图片档位缩放后重新编码并保留动画。

## 压缩强度

| 档位 | 视频 CRF / 最大分辨率 | 音频码率 | 图片质量 / 最大边长 |
| --- | --- | --- | --- |
| 轻度 | 20 / 3840 | 160k | JPEG q=2 / 2560 |
| 标准（默认） | 26 / 1920 | 128k | JPEG q=4 / 1920 |
| 强力 | 30 / 1280 | 96k | JPEG q=7 / 1280 |

- 输出文件写在原文件同目录：`原名_compressed.扩展名`；重名自动加序号，**不会覆盖原文件**。
- 压缩后如果没有变小，会删除输出并提示「已接近最优，保留原文件」。
- PPTX 内嵌媒体逐项比较，只有变小才替换，不会让 PPT 变大。
- 队列最多同时处理 2 个文件。

## 格式转换

顶栏切换「压缩 / 转换」模式。转换模式下在文件行内选择目标格式，同类型文件批量生效：

- 视频 → mp4 / mkv / webm / gif / mp3
- 图片 → jpg / png / webp / gif
- 音频 → mp3 / m4a / flac / wav / ogg

输出文件名为 `原名_converted.扩展名`，同样不会覆盖原文件；PPT 文件不支持格式转换。

## 界面语言与主题

- **语言**：桌面端与 Android 顶栏按钮可切换中文 / English，默认中文，本地记忆选择。
- **主题**：顶栏按钮循环切换 自动 → 浅色 → 深色，自动模式实时跟随系统亮暗变化，本地记忆选择。

## 应用内更新

应用启动时会自动检查新版（可在更新提示中点「关闭」停用自动检查），也可以在顶栏点「更新」手动检查。发现新版后在应用内静默下载，右下角显示下载进度；下载完成并通过签名校验后，可以选择「马上更新」（自动安装并重启）或稍后处理。

## 依赖

应用调用外部的 `ffmpeg`（图片、视频、音频以及 PPTX 内嵌媒体都需要它）。

- **完整版**安装包已内置 ffmpeg，开箱即用。
- **精简版**不内置 ffmpeg，需要系统安装或通过下面的查找顺序找到它。

查找顺序：

1. 环境变量 `FFFORGE_FFMPEG`（以及 `FFFORGE_FFPROBE`）指向的可执行文件
2. 内置资源目录（完整版安装包里的 ffmpeg）
3. 应用可执行文件同目录 / 同目录 `bin/` / `resources/` / `resources/bin/`
4. macOS：`Contents/Resources/`、`Contents/Resources/bin/`
5. 系统 `PATH`

各平台准备：

- **Linux**：`sudo dnf install ffmpeg` 或 `sudo apt install ffmpeg`（需要带 libx264 的完整版 ffmpeg）。
- **macOS**：`brew install ffmpeg`，或把 `ffmpeg` 放到 `FFForge.app/Contents/Resources/`。
- **Windows**：把 `ffmpeg.exe`（和 `ffprobe.exe`）放到 `FFForge.exe` 同目录，或加入 PATH。

## 下载

GitHub Releases 提供各平台安装包，每个平台都有两个版本：

- **完整版**（文件名含 `full`）：内置静态 ffmpeg，开箱即用。
- **精简版**（文件名含 `slim`）：不内置 ffmpeg，需要系统已有 ffmpeg 或设置 `FFFORGE_FFMPEG`。

平台覆盖：Linux x64（deb / rpm / AppImage）、Windows x64（setup.exe / portable.zip）、Android（arm64-v8a，apk）。

Android 版已内置 FFmpeg（`dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl:8.1.9`），
输出文件保存在系统「下载/FFForge」目录，压缩在后台前台服务中运行，
可随时取消。APK 使用测试签名，更新时如果签名变化需要先卸载旧版；
需要 Android 7.0（API 24）及以上，`arm64-v8a` 适用于绝大多数手机。

## 开发与构建

### 桌面端

```bash
# 前端依赖
npm install

# 开发模式
npm run tauri dev

# 发布构建（Linux 可加 --bundles deb 只打 deb 包）
npm run tauri build
```

Linux 系统依赖（Fedora）：

```bash
sudo dnf install gcc-c++ webkit2gtk4.1-devel gtk3-devel librsvg2-devel libappindicator-gtk3-devel
```

Rust 工具链：`rustup`（stable）。

其他平台需要对应的 Tauri 前置依赖：

- macOS：Xcode Command Line Tools
- Windows：MSVC 生成工具 + WebView2 Runtime

### Android 端

```bash
cd android
./gradlew :app:assembleRelease
```

需要 JDK 17+、Android SDK 35 与 build-tools 35.0.0（设置 `JAVA_HOME` 与
`ANDROID_HOME`）。产物位于 `app/build/outputs/apk/release/`，
生成 `app-arm64-v8a-release.apk`。

## 测试

```bash
cd src-tauri
cargo test --lib

cd ../android
./gradlew :app:testDebugUnitTest
```

桌面测试会用本机 ffmpeg 现场生成样片，真实跑一遍视频、音频、图片、PPTX 的压缩流程；
Android 单元测试覆盖文件类型判断、大小/节省比例格式化与 PPTX 重打包逻辑。

## 项目结构

```text
src/                     桌面前端静态页面（index.html / styles.css / main.js，无打包步骤）
src/fonts/               内置 IBM Plex Sans / Mono 字体（SIL OFL 1.1，见 OFL.txt）
src-tauri/
  src/lib.rs             桌面压缩引擎与 Tauri 命令（check_env / inspect_files / compress_file / reveal）
  src/main.rs            桌面入口
  tauri.conf.json        窗口、打包配置
  capabilities/          权限声明（dialog 打开文件）
  icons/                 各平台图标（由根目录 app-icon.png 经 `npx tauri icon` 生成）
android/                 Android 原生工程（Kotlin + Compose + FFmpegKit）
  app/src/main/java/com/taohua/ffforge/
    core/                压缩引擎、PPTX 重打包、SAF/MediaStore 保存、队列管理
    service/             前台压缩服务与通知
    ui/                  主题与 Compose 界面
.github/workflows/       GitHub Actions 全平台发布流水线（release.yml）
app-icon.png             应用图标源文件
```

## 版本记录

各版本更新内容见 [CHANGELOG.md](CHANGELOG.md)。

## 许可证

[GPL-3.0-or-later](LICENSE)

## 已知限制

- PPTX 只压缩内嵌媒体，不改动幻灯片 XML / 版式 / 动画；带密码或损坏的 PPTX 会报错。
- 图片转码依赖 ffmpeg 的 mjpeg / png / webp 编码器。
- 无 GPU 硬件编码，统一使用 libx264 CPU 编码，速度较慢但兼容性最好。
