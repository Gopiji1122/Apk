# OneShot Camera — Phase 1.5: Camera Reliability, RAW Validation & Burst Testing

Native Android Camera2 engineering validation suite for **OnePlus 8 (IN2011, Android 13 / OxygenOS 13.1, Snapdragon 865)**.

## Objectives Covered
1. **Camera Lifecycle Fix:** Dual-executor serial command & callback architecture (`commandExecutor` + `callbackExecutor` + `imageExecutor`), strict state machine (`CLOSED -> OPENING -> OPEN -> CONFIGURING -> READY -> CLOSING`), and `onClosed()` future synchronization.
2. **RAW & DNG Validation:** Rear IMX586 `RAW_SENSOR` capture, TIFF/DNG header verification, Black/White level, CFA pattern, Color/Calibration matrices, Bayer buffer statistics, and Front Cam 1 RAW discrepancy diagnostics.
3. **Manual Controls Verification:** Automated `CaptureResult` readback verification for ISO (100–1600), Shutter Speeds, Manual White Balance + RGB gains, Manual Focus distance, Exposure Compensation, and OIS modes.
4. **Multi-Frame Burst Testing:** 3/5/8-frame JPEG bursts, 3/5-frame YUV_420_888 bursts, RAW burst sequences, and simultaneous RAW+JPEG stream support testing with `SENSOR_TIMESTAMP` interval & frame drop metrics.
5. **Performance & Thermal Stability:** Open/Close timing, measured preview FPS, capture latency, heap memory, battery temperature, and 20 consecutive capture cycle stress testing.
6. **Offline Deliverables:** Exports JSON & TXT reports plus original `.jpg` and `.dng` captures to `Downloads/OneShotCamera/Phase1_5/`.
