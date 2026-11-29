# OneShot Camera — Phase 2: RAW Image Processing Engine

Native Android Camera2 + C++17 NDK computational photography application for **OnePlus 8 (IN2011, Android 13 / OxygenOS 13.1, Snapdragon 865)**.

## Architecture & Deliverables
1. **Preserved Phase 1.5 Lifecycle Engine:** Three-thread deadlock-free Camera2 pipeline (`OneShot-CmdExec`, `OneShot-CamCbThread`, `OneShot-ImgThread`) with strict state transitions and zero frame leaks.
2. **Phase 1.5 Validation Fixes:**
   - **Manual Focus Settling & Sharpness Verification:** Waits for `LENS_STATE_STATIONARY` on repeating preview at `0D, 1D, 3D, 8D` and verifies optical focus change via Tenengrad center sharpness.
   - **Real Timestamp & Frame Accounting:** Logs both `CaptureResult.SENSOR_TIMESTAMP` and `Image.timestamp`, flags missing timestamps, and separates `received`, `processed`, `saved`, and `closed` buffer counts.
   - **OIS Metadata vs Physical Jitter:** Separates `LENS_OPTICAL_STABILIZATION_MODE` readback from measured inter-frame pixel RMS shift at `1/15s`.
   - **Memory & Leak Tracking:** Tracks Java heap, Native heap, PSS, and native RAW buffer allocations across repeated cycles.
3. **15-Stage C++17 NDK RAW Development Pipeline (`raw_engine.cpp`):**
   - Row/pixel-stride Bayer extraction -> Per-channel black-level subtraction -> White-level normalization -> Dynamic CFA (`RGGB`/`BGGR`/`GRBG`/`GBRG`) -> Malvar-He-Cutler 5x5 gradient-corrected demosaicing -> Highlight-safe WB gains -> DNG `ForwardMatrix` + Bradford D50->D65->Linear sRGB -> Filmic luminance-preserving tone mapping + shadow/highlight recovery -> Sensor-noise-profile-guided YCbCr/luma bilateral denoising -> Edge-aware unsharp mask -> IEC 61966-2-1 sRGB OETF -> 97% EXIF JPEG.
4. **Stage-by-Stage & Stock Camera Comparison Tool:** Generates and visualizes Original DNG, Stage 1 Basic Demosaic, Stage 2 Color-Corrected, Stage 3 Final Processed, Multi-Frame Merged, and imported Stock Camera JPEGs with interactive wipe slider.
5. **Multi-Frame RAW Burst NR Prototype:** 3-frame and 5-frame `RAW_SENSOR` burst capture, half-res green tile SAD registration, motion/ghosting rejection, and temporal Bayer averaging.

## Build
- **GitHub Actions:** Push to GitHub and download `app-debug.apk` directly from the **Releases** tab.
- **Local:** Open in Android Studio (JDK 17 + NDK 27 + CMake 3.22.1) or run `gradle assembleDebug`.
