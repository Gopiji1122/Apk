# Aura Studio v2.0.0 — Pro Offline ONNX Multimedia Suite

Companion app to **Aura AI** (`com.gopiji.aurastudio`, `versionCode = 2`, `arm64-v8a`, ONNX Runtime `1.26.0`).

## Major Upgrades in v2.0.0
- **Seamless HD Upscaler (Zero Reshape Crashes):** Permanent `64x64` edge-tile padding with border-pixel replication + `8px` overlap seam blending so Swin2SR / Real-ESRGAN works on any aspect ratio, plus built-in 2× Unsharp-Mask HD fallback.
- **Interactive Before / After Split Slider:** Drag a vertical divider over the preview to compare Original vs. Upscaled / Cutout live.
- **1-Tap Studio Backdrop Replacer:** Place any transparent PNG cutout onto Studio White, Pure Black, Solid Colors, DSLR Blur BG, or a Custom Gallery Photo.
- **Direct Save to Gallery & Downloads (`MediaStore`):** Saves PNGs straight to `Pictures/AuraStudio` and WAV/SRT/VTT files straight to `Downloads/AuraStudio`.
- **Voiceover + Offline Audio Noise Cleaner:** Auto-detects all installed offline Android voices + built-in DSP WAV Noise Cleaner (80 Hz high-pass hum filter + smooth noise gate + peak normalizer).
- **Subtitle Studio Pro (`.SRT` & `.VTT`):** Adjustable speech detection threshold, **Script Auto-Aligner**, timestamp nudge (`+0.3s`), add/delete captions, and direct `.SRT` / `.VTT` export.
- **Touch-Interactive Thumbnail Canvas (16:9 & 9:16):** Drag & corner-resize cutouts and multiple Hindi/English text layers directly on the canvas with pill badges.
- **Foreground Service & Exports History:** Keeps long AI jobs alive when the screen locks and lets you manage/share recent exports from the Model Hub tab.
