# OneShot Camera — Phase 1: OnePlus 8 Hardware Diagnostic

Native Android Camera2 API diagnostic application built in Kotlin + Jetpack Compose for the **OnePlus 8 (IN2011, Android 13 / OxygenOS)**.

## Features
- Enumerates all exposed Camera2 IDs, logical/physical cameras, and hardware levels.
- Reports RAW_SENSOR, Manual Sensor, Manual Post-Processing, OIS, Video Stabilization, Flash, Zoom, Focus, ISO, Exposure Time, AE Compensation, FPS ranges, Sensor physical/pixel array sizes, and ISP correction modes.
- Live Camera2 preview, Autofocus test, JPEG capture test, RAW DNG capture test, and 3x Open/Close reliability test.
- Exports both readable `.txt` and structured `.json` reports to `Downloads/OneShotCamera/`.

## Build
- **GitHub Actions:** Push to GitHub and download the `OneShot-Diag-Debug-APK` artifact from the Actions tab.
- **Local:** Open in Android Studio (JDK 17) or run `gradle assembleDebug`.
