# MediaVault

Personal, 100% offline-engine Android media browser, downloader, WhatsApp Status saver, and offline media player built with **Kotlin**, **Jetpack Compose (Material 3)**, **yt-dlp**, **FFmpeg**, **aria2c**, and **Media3 ExoPlayer**.

## Features
- **Full In-App Browser**: Browse YouTube, Instagram, Facebook, X, and any public website with persistent cookies (supports logged-in sessions), quick shortcuts, URL/link paste bar, and desktop mode toggle.
- **Smart Floating Red Download Button**: Automatically springs into view when playable video/audio or supported media pages are detected via URL matching and real-time `WebView` stream sniffing (`.mp4`, `.m3u8`, `.mpd`, `.mp3`, `.webm`, `.m4a`).
- **VidMate-Style Format Picker**: Selectable Audio (MP3/M4A 128–320kbps) and Video (360p to 4K) formats with exact/estimated file sizes, frame rates, thumbnail, title, and duration.
- **Maximum-Speed Engine**: Powered by `yt-dlp` + `FFmpeg` + `aria2c` (parallel fragment downloads) with session cookie handoff and in-app `yt-dlp` updater.
- **Background Download Manager**: Foreground Service with live progress notifications, Room persistence, cancel/retry, and Scoped Storage saving to `Downloads/MediaVault`.
- **WhatsApp & WhatsApp Business Status Saver**: Android 11–14+ SAF-based viewer with one-tap Save to Gallery and Share.
- **Built-in Offline Media Player**: Media3 ExoPlayer with full video & audio playback.
- **Share-Sheet Integration**: Share any URL directly from another app into MediaVault.

## Build via GitHub Actions
1. Push this repository to GitHub on the `main` branch.
2. Open the **Actions** tab and run **Build MediaVault APK** (or let it trigger automatically on push).
3. Download **MediaVault-arm64-APK** from the workflow artifacts and install on your Android device.

## v1.4.0 changes
See CHANGELOG.md.
