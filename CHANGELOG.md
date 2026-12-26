# 更新日志

版本号遵循语义化版本（主版本.次版本.修订号）。

## [1.3.14] - 2026-12-27

### Added

- Update source now detects region by IP: mainland China checks and downloads through six GitHub mirrors with automatic fallback to GitHub; other regions connect directly to GitHub
- Update check timeout reduced from 20 seconds to 4 seconds

### 新增

- 更新源按 IP 识别地区：中国大陆优先通过 6 个 GitHub 加速镜像检查与下载，全部失败自动回退 GitHub；其他地区直连 GitHub
- 更新检查超时从 20 秒缩短到 4 秒

## [1.3.13] - 2026-12-27

### Fixed

- Checking for updates no longer starts downloading automatically; the update card shows notes after a manual check, and clicking the button again starts downloading
- Update notes stay visible while downloading and after the download finishes

### 修复

- 点击检查更新发现新版本后不再自动下载；手动检查后悬停卡片可查看简介，再次点击按钮才开始下载
- 下载中和下载完成后更新简介保持显示

## [1.3.12] - 2026-12-27

### Changed

- Update notes scrollbar is now thin and subtle to fit the card, and scrolling anywhere over the update card scrolls the notes

### 变更

- 更新简介滚动条改为细淡样式融入卡片，鼠标在卡片任意位置滚轮都可滚动简介

## [1.3.11] - 2026-12-27

### Changed

- The top-bar update button now performs every update action directly: clicking when an update is available starts downloading, and clicking when ready installs and restarts
- The update card now pops up on hover over the update button and shows update notes and progress

### 变更

- 顶栏更新按钮合并全部操作：发现更新点击直接下载，下载完成点击直接安装并重启
- 更新卡片改为鼠标悬停在更新按钮上时弹出，仅展示更新简介与下载进度

## [1.3.10] - 2026-12-27

### Changed

- Reverted language toggle labels to `EN` / `中文`

### Fixed

- Removed the bottom toast for failed update checks; failure status and error details stay on the top-bar update button

### 变更

- 恢复语言切换按钮文案为 `EN` / `中文`

### 修复

- 移除检查更新失败时的底部文字提示，失败状态和错误详情只显示在顶栏更新按钮上

## [1.3.9] - 2026-12-27

### Changed

- Language toggle now shows `EN` in Chinese and `ZH` in English

### 变更

- 语言切换按钮改为中文界面显示 `EN`、英文界面显示 `ZH`

## [1.3.8] - 2026-12-27

### Fixed

- Failed update checks, downloads, and installs now show a red failure status on the top-bar update button with error details on hover; clicking the button retries

### 修复

- 检查更新、下载或安装失败时，顶栏更新按钮显示红色失败状态，悬停可看具体错误，点击按钮重试

## [1.3.7] - 2026-12-27

### Added

- Download progress fill inside the top-bar update button, while keeping the progress bar in the update card

### 新增

- 顶栏更新按钮新增下载进度背景填充，更新卡片中的进度条保留

## [1.3.6] - 2026-12-27

### Fixed

- White flash when opening the app: the saved theme now applies before CSS, and the window is shown only after the first frame is ready

### 修复

- 修复打开应用时闪白屏：保存的主题在 CSS 前应用，窗口在首帧就绪后才显示

## [1.3.5] - 2026-12-27

### Changed

- Simplified the dropzone format hint to category-only labels

### 变更

- 简化拖拽区的格式提示，只保留类别名称

## [1.3.4] - 2026-12-26

### Added

- Cancel download button while an update is downloading; cancelling stops the transfer and returns to the initial state

### Fixed

- Update notes now follow the interface language instead of always showing the English section first

### 新增

- 更新下载过程中新增「取消下载」按钮；取消后立即中止下载并回到初始状态

### 修复

- 更新简介现在跟随界面语言显示，不再总是先显示英文段落

## [1.3.3] - 2026-12-26

### Fixed

- The update progress bar now starts empty (0%) instead of showing a 35% indeterminate fill before download progress arrives.

### 修复

- 更新下载进度条初始显示为 0%，不再在收到下载进度前显示 35% 的占位进度

## [1.3.2] - 2026-12-26

### Changed

- After a manual update check finds no newer version, the update button now shows "Up to date" and keeps it until the next click, instead of showing a toast.

### 变更

- 手动检查更新且已是最新时，按钮内显示「已是最新版本」并保持到下次点击，不再弹出 toast

## [1.3.1] - 2026-12-26

### Fixed

- Fixed in-app updates failing on Linux RPM installs (Fedora rpm 6 defaults to `%_pkgverify_level all`, which rejects unsigned packages). RPM updates now install via `pkexec rpm -U --nosignature` after the updater's signature verification passes. Users on 1.2.1 / 1.3.0 need to install 1.3.1 manually once (`sudo rpm -U --nosignature FFForge-1.3.1-...rpm`); later updates work in-app.

### 修复

- 修复 Linux RPM 版应用内更新失败的问题（Fedora rpm 6 默认 `%_pkgverify_level all`，拒绝未签名的 RPM 包）。更新器完成签名校验后，RPM 改为通过 `pkexec rpm -U --nosignature` 安装。1.2.1 / 1.3.0 用户需手动安装一次 1.3.1（`sudo rpm -U --nosignature FFForge-1.3.1-...rpm`），之后即可在应用内更新

## [1.3.0] - 2026-12-26

### Added

- Bilingual interface: switch between Chinese and English in the top bar on desktop and Android; Chinese remains the default
- Appearance switch on desktop and Android: Auto (follow system), Light, and Dark; the choice is saved locally
- `README_EN.md` English documentation

### Fixed

- Update card now uses the correct light/dark theme colors instead of a white background with dark text

### Changed

- Trimmed release artifacts: Windows ships `-setup.exe` and `portable.zip` only; Android ships `arm64-v8a` only
- Existing v1.0.0 / v1.1.0 releases no longer include macOS `.dmg` assets

### 新增

- 中英双语界面：桌面端与 Android 顶栏可一键切换中文 / English，默认中文
- 桌面端与 Android 主题切换：自动（跟随系统）/ 浅色 / 深色，本地记忆选择
- 新增英文文档 `README_EN.md`

### 修复

- 修复「检查更新」卡片在亮暗主题下配色错误（白底黑字）的问题

### 变更

- 精简发布产物：Windows 仅保留 `-setup.exe` 与 portable zip，Android 仅保留 `arm64-v8a`
- 现有 v1.0.0 / v1.1.0 Release 移除 macOS `.dmg` 资产与说明

## [1.2.1] - 2026-12-25

### 修复

- 修复拖入文件时高亮框被放大导致左右边框被裁切的问题
- 修复顶部 ffmpeg 状态标签版本号被截断、只显示分隔符 `·` 的问题

### 文档

- README 下载平台列表移除 macOS 说明

## [1.2.0] - 2026-12-25

### 新增

- 格式转换模式：顶栏切换「压缩 / 转换」，每个文件可选择目标格式，同类型文件批量应用；输出 `原名_converted.<扩展名>`，不覆盖原文件；PPT 不支持转换
- 应用内更新：页面角落显示更新卡片与下载进度条，下载完成后可选择「马上更新」或关闭自动更新；更新包经过签名校验，full / slim 分别使用 `latest.json` / `latest-slim.json`

### 变更

- 发布矩阵移除 macOS，仅构建 Linux x64、Windows x64 与 Android
- 版本号升至 1.2.0

### 修复

- 移除「检查更新」不确定进度条里多余的平移动画

## [1.1.0] - 2026-12-25

### 新增

- 支持更多常见视频、图片、音频格式
- GIF 压缩保留动画并重新编码
- 原生 Android 应用（Kotlin + Jetpack Compose + FFmpegKit Full-GPL），已内置 FFmpeg，文件保存在「下载/FFForge」

### 变更

- 版本号由 1.0.1 调整为 1.1.0，并重新构建发布包

## [1.0.0] - 2026-12-24

### 新增

- 首个正式版：Tauri 2 本地压缩工具，支持视频、PPTX/PPTM、图片、音频，支持批量队列、拖拽添加与轻度/标准/强力三档强度
- Linux（`.deb` / `.rpm` / `.AppImage`）、Windows（`.msi` / `-setup.exe` / `portable.zip`）与 Android（`arm64-v8a` / `x86_64`）产物
- 提供内置 ffmpeg 的完整版与使用系统 ffmpeg 的精简版
