# Aura Studio v1.0.0 — Offline Multimedia ONNX AI Hub

Companion app to **Aura AI** (`com.gopiji.aurastudio`, `versionCode = 1`, `arm64-v8a`).

## Included Studios
- **Image Studio (`ONNX Runtime 1.20.0`):**
  - 1-Tap **Background Remover** (supports `RMBG-1.4`, `U2-Net`, `MODNet` `.onnx` models) → Transparent PNG cutout.
  - **Tiled HD Photo Upscaler** (supports `Real-ESRGAN` / `Swin2SR` `.onnx` models with `64x64` tiling to prevent OOM) + fast 2× HD fallback.
  - Direct **"Use in Thumbnail"** handoff.
- **Voiceover Studio (TTS):** Offline Hindi / Indian English / US / UK voiceover generator with speed/pitch sliders, live preview, and direct **`.wav` export**.
- **Subtitle Studio (`.SRT`):** Offline `MediaExtractor` + `MediaCodec` audio decoder for MP4/MP3/M4A/WAV files with energy-based speech timestamp detection, inline caption editor, and **`.srt` export**.
- **Hybrid Thumbnail Studio:** 1280×720 YouTube HD canvas combining gradients/background photos, transparent PNG cutouts, and crisp outlined Hindi/English headlines.
- **Model Hub & Smart RAM Manager:** Resumable ONNX pack downloads, local `.onnx` importer, CPU thread limiter (2–6 threads), and automatic **One-Model-at-a-Time** RAM unloading.
