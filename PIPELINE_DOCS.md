# OneShot Camera Phase 2 — RAW Processing & Multi-Frame Pipeline Documentation

## 1. Sensor & Metadata Extraction
- Reads `CameraCharacteristics` and `TotalCaptureResult` dynamically per camera ID:
  - Rear Cam 0 (Sony IMX586): `4000x3000`, CFA `RGGB (0)`, Static/Dynamic Black Level `[64, 64, 64, 64]`, White Level `1023`.
  - Front Cam 1: `2328x1748`, CFA `BGGR (3)`, Static/Dynamic Black Level `[64, 64, 64, 64]`, White Level `1023`.
- Extracts `SENSOR_FORWARD_MATRIX1` (or derives `Cam_to_XYZ_D50` from `SENSOR_COLOR_TRANSFORM1` and `SENSOR_CALIBRATION_TRANSFORM1` if `ForwardMatrix1` is absent).
- Extracts `CaptureResult.COLOR_CORRECTION_GAINS` (fallback `1.0 / SENSOR_NEUTRAL_COLOR_POINT`) and `CaptureResult.SENSOR_NOISE_PROFILE` `(S, O)`.

## 2. 15-Stage C++17 NDK Single-Frame Pipeline
1. **RAW Buffer Extraction:** Zero-copy direct `ByteBuffer` pointer access (`GetDirectBufferAddress`) or parsed uncompressed 16-bit TIFF/DNG IFD buffer.
2. **Stride Handling:** Indexes `src + y * rowStrideBytes + x * pixelStrideBytes` into contiguous `uint16_t[width * height]`.
3. **Black-Level Subtraction:** Subtracts CFA-phase black level `bl[phase]` and clamps at `0.0f`.
4. **White-Level Normalization:** Divides by `(whiteLevel - bl[phase])` into `[0.0f, 1.0f]` linear sensor space.
5. **CFA Pattern Handling:** Resolves `R`, `Gr`, `Gb`, `B` phase at `(x, y)` for `RGGB`, `GRBG`, `GBRG`, and `BGGR`.
6. **Demosaicing:** Malvar-He-Cutler (2004) 5x5 gradient-corrected linear interpolation with mirrored boundary handling.
7. **White-Balance Correction:** Multiplies linear RGB by normalized `[wbR, 1.0, wbB]` with soft highlight desaturation above `0.88` to prevent magenta highlight clipping.
8. **Camera Color Space -> CIE XYZ (D50):** Multiplies balanced camera RGB by 3x3 `ForwardMatrix`.
9. **XYZ (D50) -> Linear sRGB (D65):** Applies Bradford chromatic adaptation (`D50 -> D65`) composed with IEC 61966-2-1 `XYZ_D65 -> Linear sRGB`.
10. **Exposure & Filmic Tone Mapping:** Applies EV gain and luminance-preserving shoulder compression (`Y_out = Y / (1 + Y / W)`) while keeping `(R/Y, G/Y, B/Y)` chromaticity intact.
11. **Highlight & Shadow Handling:** Parametric shadow lift in dark luminance and smooth highlight roll-off above `0.75`.
12. **Noise Reduction:** Converts to `YCbCr`, computes noise floor $\sigma = \sqrt{S \cdot Y + O}$ from `SENSOR_NOISE_PROFILE`, and applies a 5x5 edge-preserving bilateral filter to chroma (`Cb, Cr`) and gentle luma bilateral smoothing.
13. **Detail-Preserving Sharpening:** Thresholded luminance unsharp mask that suppresses flat-area noise amplification.
14. **sRGB OETF Encoding:** Standard piecewise linear/power-2.4 gamma curve quantized to 8-bit `ARGB_8888`.
15. **High-Quality JPEG Export:** Compresses at 97% quality with EXIF metadata (`ExifInterface`).

## 3. Multi-Frame RAW Burst Alignment & Temporal NR
1. Captures 3 or 5 `RAW_SENSOR` frames via `captureBurst()` with locked ISO and exposure time.
2. Selects the sharpest reference frame using center green Laplacian/gradient energy.
3. Downsamples green channels to `width/2 x height/2` and runs coarse-to-fine SAD block matching (`64x64` tiles, `+-20` px search radius).
4. Rejects frames with excessive global motion and rejects individual tiles whose post-alignment MAD exceeds the noise-floor threshold (preventing ghosting on moving subjects).
5. Averages accepted aligned Bayer pixels per CFA phase, scales noise profile variance by `1 / effectiveFrameCount`, and develops the merged Bayer frame through the 15-stage pipeline.
