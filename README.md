<div align="center">
  <img src="docs/screenshots/icon.png" width="84" alt="Velo logo" />
  <h1>Velo</h1>
  <p>A fast, modern Android media downloader and offline player built with Kotlin, Jetpack Compose, and Material 3.</p>
</div>

## Screenshots

<p align="center">
  <img src="docs/screenshots/add.jpg" width="260" alt="Velo Add screen" />
  &nbsp;&nbsp;&nbsp;
  <img src="docs/screenshots/files.jpg" width="260" alt="Velo My Files screen" />
</p>

## Features

- **Aurora glassmorphism UI** — 4-tab layout (`Add`, `Downloads`, `Files`, `Settings`) with 3 background modes (`Aurora`, `Light`, `Pure black`) and 9 selectable gradient color themes.
- **Fast link parsing** — Instant YouTube metadata/format fetching via native Innertube API with `yt-dlp` fallback for other sites, clipboard detection, and direct Share (`ACTION_SEND`) support.
- **High-speed parallel downloads** — Chunked byte-range `OkHttp` engine with configurable parallel connections (`2`, `4`, `6`, or `8`), background foreground service, pause/resume/retry, and automatic saving (`Downloads/Velo` & `Music/Velo`).
- **Flexible formats** — Choose video quality (`1080p`–`360p` MP4) or audio only (`MP3` / `M4A`, `128`–`320 kbps`).
- **Organized My Files** — Search, filter, sort, quick-action tiles, colored `VIDEO`/`AUDIO` badges, overflow actions, and multi-select batch management.
- **Built-in player** — AndroidX Media3 playback with Picture-in-Picture, adjustable playback speed, seek gestures, and background audio controls.
- **Grouped Settings & updates** — Clean iOS-style Settings hub with Appearance, Downloads, Player, Storage cleanup, FAQ, auto-updating extractors, and English / Arabic (RTL) localization.

## Build

Requires Android Studio with **JDK 17** and Android SDK (API 24+).

```bash
./gradlew assembleRelease
```

## License

For personal use only. Please respect copyright and platform terms of service.
