# Changelog

## 1.4.0
### Fixed
- **Downloads failing / files not found on Android 10+**: downloads now run in app-private storage and are published
  to Downloads/MediaVault through MediaStore (direct writes to the public Downloads folder are blocked by scoped storage).
- **Media Library empty on Android 11+**: library now reads from MediaStore instead of listing a folder.
- **Play / Share / Delete** now work with content:// URIs (no more `Uri.fromFile` crashes).
- **"null" uploader / thumbnail / wrong audio detection**: JSON `null` values from yt-dlp were read as the text "null".
- **Stuck downloads**: items left "Downloading" after the app was killed are marked Interrupted so they can be retried.
- **Cancel while queued** no longer starts the download anyway; cancel is no longer overwritten by late progress updates.
- **Browser reset on tab switch**: the browser stays alive (pages, logins, scroll) and pauses when hidden; Back no longer
  controls a hidden browser; WebView is destroyed properly.
- WhatsApp status PNG/WEBP now saved with the correct MIME type.

### Improved
- Progress DB writes throttled (smoother UI, less battery); aggregated notification for multiple downloads.
- Removed `--no-check-certificates` (TLS verification back on); WebView file access disabled.
- Removed unneeded READ_MEDIA_* permissions and legacy storage flag; backups disabled (cookies/DB stay private).
- Tab transitions animated; player keeps the screen on.
