<div align="center">
  <img src="docs/screenshots/icon.png" width="84" alt="Velo logo" />
  <h1>Velo</h1>
  <p>A clean, lightweight Android media downloader and offline player built with Kotlin, Jetpack Compose, and Material 3.</p>
</div>

## Screenshots

<p align="center">
  <img src="docs/screenshots/home.jpg" width="260" alt="Velo Home screen" />
  &nbsp;&nbsp;&nbsp;
  <img src="docs/screenshots/formats.jpg" width="260" alt="Velo Format selector sheet" />
</p>

## Features

- **Fast link parsing** — Paste links, use clipboard auto-detection, or share directly from other apps (`ACTION_SEND`).
- **Flexible formats** — Choose video quality (`1080p`–`360p` MP4) or audio only (`MP3` / `M4A`, `128`–`320 kbps`).
- **Background downloads** — Runs in a foreground service with pause, resume, cancel, retry, and automatic media saving (`Downloads/Velo` & `Music/Velo`).
- **Built-in player** — Smooth AndroidX Media3 playback with Picture-in-Picture, speed toggle, seek gestures, and background audio controls.
- **Auto-updating engine** — Keeps `yt-dlp` updated automatically, plus seamless in-app APK updates from GitHub Releases.
- **Modern UI** — Minimal dark and light themes with Dynamic Color support and English / Arabic localization.

## Build

Requires Android Studio with **JDK 17** and Android SDK (API 24+).

```bash
./gradlew assembleRelease
```

## License

For personal use only. Please respect copyright and platform terms of service.
