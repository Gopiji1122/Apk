# Aura Vid Downloader

A lightweight, local-first, privacy-focused Android browser and media manager for personally authorized downloads, built with Kotlin, Jetpack Compose, Material 3, OkHttp, Room, DataStore, and AndroidX Media3.

## Key Capabilities
- **Home**: URL paste & media detection, active download summary, customizable Quick-Access website grid, recent downloads, and Status Saver / Playlist shortcuts.
- **In-App Browser**: Multi-feature WebView with Safe Browsing, HTTPS enforcement/HTTP warning, desktop mode, private tab toggle, bookmarks, history, Android file chooser, and an in-browser floating download button for directly exposed non-DRM media.
- **Download Engine**: OkHttp streaming to `.part` temp files, byte-range resume with `ETag`/`If-Range`, HTTP 429 `Retry-After` backoff, foreground service notifications, process-death reconciliation, and MediaStore/SAF saving.
- **Playlists & YouTube Metadata**: Generic multi-select direct media queueing plus official YouTube Data API v3 metadata/playlist inspection and official YouTube offline handoff (no unofficial stream extraction).
- **WhatsApp Status Saver**: Privacy-first SAF folder selection (`ACTION_OPEN_DOCUMENT_TREE`) and manual file picker import fallback.
- **Library & Player**: Local Videos/Audio/Favorites library with Media3 ExoPlayer playback and Media3 Transformer local audio extraction.

## Building with GitHub Actions
Push all files directly to your GitHub repository root (with `.github/workflows/android-ci.yml` intact). GitHub Actions will automatically test, lint, and build `app-debug.apk` under the **Actions** tab.
