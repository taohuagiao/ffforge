# FFForge

一个本地运行的跨平台桌面应用（Tauri 2 + Rust），用来压缩**视频、PPT、图片、音频**。所有处理都在本机完成，不上传任何文件。

## 支持格式

| 类型 | 输入 | 输出 |
| --- | --- | --- |
| 视频 | mp4 / mov / mkv / avi / webm / flv / wmv / m4v / ts / mpg / mpeg | mp4（H.264 + AAC，faststart） |
| PPT | pptx / pptm | 原地保留结构，只重压 `ppt/media/` 里的图片、视频、音频 |
| 图片 | jpg / jpeg / png / webp / bmp / tif / tiff | 带透明通道的 PNG 保留 PNG，其余转 JPG；WebP 输出 WebP |
| 音频 | mp3 / wav / flac / m4a / aac / ogg / opus / wma | mp3 输出 mp3，其余输出 m4a（AAC） |

不支持：旧版 `.ppt`（请先另存为 `.pptx`）、`.gif`（动图压缩会丢失帧）。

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

平台覆盖：Linux x64（deb / rpm / AppImage）、Windows x64（msi / setup.exe / portable.zip）、macOS Universal（Apple Silicon + Intel，dmg）。

## 开发与构建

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

## 测试

```bash
cd src-tauri
cargo test --lib
```

测试会用本机 ffmpeg 现场生成样片，真实跑一遍视频、音频、图片、PPTX 的压缩流程。

## 项目结构

```text
src/                     前端静态页面（index.html / styles.css / main.js，无打包步骤）
src/fonts/               内置 IBM Plex Sans / Mono 字体（SIL OFL 1.1，见 OFL.txt）
src-tauri/
  src/lib.rs             压缩引擎与 Tauri 命令（check_env / inspect_files / compress_file / reveal）
  src/main.rs            桌面入口
  tauri.conf.json        窗口、打包配置
  capabilities/          权限声明（dialog 打开文件）
  icons/                 各平台图标（由根目录 app-icon.png 经 `npx tauri icon` 生成）
.github/workflows/       GitHub Actions 全平台发布流水线（release.yml）
app-icon.png             应用图标源文件
```

## 许可证

[GPL-3.0-or-later](LICENSE)

## 已知限制

- PPTX 只压缩内嵌媒体，不改动幻灯片 XML / 版式 / 动画；带密码或损坏的 PPTX 会报错。
- 图片转码依赖 ffmpeg 的 mjpeg / png / webp 编码器。
- 无 GPU 硬件编码，统一使用 libx264 CPU 编码，速度较慢但兼容性最好。
