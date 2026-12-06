# NekoSpeak release notes

## [1.5.9 — Third-party reader connections](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.9)

- Reader apps can now bind directly to the speech engine without a system-only permission. Install over 1.5.8 to keep downloaded models and saved voices.

## [1.5.8 — Phonon presets and voice files](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.8)

- Removed the Phonon recording encoder and its download option. Opening the updated app removes the retired 1.5.7 encoder file, not your existing voices or speech models. Phonon English retains compatible Gradium voice-file import; both banks retain preset playback.
- Unavailable Phonon previews report an error instead of speaking with a substitute voice. Saved private voices can be removed individually from their voice cards. Pocket and Reverb recording remain available.
- Install over stable 1.5.7; do not uninstall or clear app data.

## [1.5.7 — Android reader and voice selection updates](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.7)

- **Correction:** Phonon recording-based enrollment was withdrawn: it did not reliably reproduce the speaker. Previously published 1.5.7 APKs may still display the retired option; use presets or an existing compatible voice file instead.
- [Android reader setup](README.md#start-reading) and [per-model settings](docs/model-settings.md) describe how to choose an installed voice for a reading language.
- Choose one installer: [ARM64 / ARMv8 (`arm64-v8a`)](https://github.com/siva-sub/NekoSpeak/releases/download/v1.5.7/NekoSpeak-1.5.7-arm64.apk) · [32-bit ARM (`armeabi-v7a`)](https://github.com/siva-sub/NekoSpeak/releases/download/v1.5.7/NekoSpeak-1.5.7-armeabi-v7a.apk) · [Universal](https://github.com/siva-sub/NekoSpeak/releases/download/v1.5.7/NekoSpeak-1.5.7-universal.apk). See [upgrade compatibility](docs/upgrade-verification.md) before updating.
- [Test evidence](docs/github-issue-triage.md) distinguishes physical handset verification from automated tests. The two-minute limit was tested automatically; it is not a guarantee of improved voice similarity.

## Earlier development notes: Kokoro voice catalog expansion

## Removed

- **OmniVoice engine references** (was never implemented). The README and badges
  previously advertised an "OmniVoice" diffusion TTS with 600+ languages, but no
  implementation code ever shipped. Users attempting to download it saw progress
  stall at ~80% because the model does not exist. All OmniVoice references have
  been removed from the README, and `EngineFactory` now defensively resets any
  stale `omnivoice` preference back to Kokoro so existing installs keep working.
  - Fixes: #12, #13, #14, #15

## Added

- Dynamic Kokoro voice catalog loaded from installed `voices-v1.0.bin` instead of hardcoded subset lists.
- Language-aware phonemization routing for Kokoro voices using voice-family metadata.
- Locale-aware voice reporting improvements for Android TTS integration (`onGetVoices`, language checks, voice data check activity).
- **Arabic diacritization (Libtashkeel).** Undiacritized Arabic is unusable for TTS.
  NekoSpeak now integrates the Libtashkeel ONNX model (~5MB, MIT) to predict the
  missing harakat before phonemization. The model is downloaded on demand (it
  appears in the model manager); if absent, Arabic TTS degrades gracefully to the
  unvocalized path instead of failing. Faithful Kotlin port of mush42/libtashkeel.
  - Fixes: #8
- **Supertonic engine (Supertone).** New multilingual TTS engine replacing the
  deprecated OmniVoice. 99M parameters, **31 languages**, 44.1kHz, CPU-only ONNX
  with 10 built-in voices (M1–M5, F1–F5). Faithful Kotlin port of the official
  `supertone-inc/supertonic` inference (4-session pipeline: duration predictor →
  text encoder → vector-estimator denoising loop → vocoder). int8 weights
  preferred. Selectable in Settings → AI Model.
- **MOSS-TTS-Nano engine (OpenMOSS).** Second multilingual option — 100M params,
  **20 languages**, 48kHz stereo, zero-shot voice cloning from a reference clip.
  Apache 2.0. Faithful Kotlin port of the official ONNX CPU runtime
  (5-session autoregressive pipeline with KV-cache). Greedy sampling path.
  Selectable as `moss_nano`.
- **Misaki BART fallback (faithful English G2P).** Closes the real faithfulness
  gap vs upstream misaki: out-of-dictionary English words now go through the tiny
  PeterReid BART seq2seq model (same phoneme inventory as the rest of Misaki)
  instead of eSpeak. eSpeak remains as a secondary fallback when the BART model
  isn't downloaded. Run `scripts/export_bart_fallback_onnx.py` on a Python build
  machine to produce the ONNX + vocab sidecar, then host them.
  - See `docs/MOSS_NANO_PLAN.md` and `docs/MISAKI_FAITHFUL_PORT_PLAN.md` for the
    full roadmap and verification steps.

## Changed

- Unified default Kokoro fallback voice via shared catalog constant.
- Onboarding now reads available Kokoro voices from the installed pack.
- **Audio routing diagnostics.** NekoSpeak does not choose the audio stream — it
  returns PCM via the standard `SynthesisCallback`, and the Android framework
  picks the route. To help diagnose routing complaints (speech going to the
  earpiece / call stream on some devices), each synthesis now logs a snapshot of
  the framework-side audio state (mode, active output devices, Bluetooth SCO,
  speaker) into the support report. See `docs/AUDIO_ROUTING.md`.
  - Addresses: #19

## Fixed

- **Piper engine UI lag / jerky scrolling.** The Piper ONNX session was created
  with a hardcoded **1 thread**, saturating a single core and freezing the UI.
  It now uses the user-configured CPU thread count (default 6), matching the
  Kokoro and Pocket-TTS engines.
  - Fixes: #11 (Piper lag part)
- **Crash loop after a failed voice clone.** Cloned-voice loading caught only
  `Exception`, so an `OutOfMemoryError` from a partially-written clone could take
  down engine init and crash the app on every launch. Loading now catches
  `Throwable`, validates embeddings for NaN/Inf, and quarantines corrupt files
  (`.bin` -> `.bin.corrupt`) so they cannot repeat the failure.
  - Fixes: #4
- **Pocket-TTS / model downloads failing mid-way.** The downloader had no retry,
  no resume, and no size validation; any network blip deleted the partial file
  and the next attempt restarted from zero. Downloads now retry up to 3 times,
  resume via HTTP Range from the existing partial, and verify the final size
  against `Content-Length` before accepting the file.
  - Fixes: #14 (and improves reliability for #12-15)

---

# Release v1.4.2 - Clone Stability & In-App Diagnostics 🛠️

## 🐛 Bug Fixes

### Fixed Pocket-TTS clone crashes on some devices

- **Issue**: App could close during voice cloning when a second full Pocket-TTS engine was initialized in parallel.
- **Fix**: Added a clone-only Pocket-TTS engine mode that loads only the required `mimi_encoder` model for voice embedding.
- **Result**: Lower peak memory usage during cloning and improved stability.

### Added explicit clone failure feedback

- Clone failures now show a user-facing snackbar instead of failing silently.
- Improves accessibility for TalkBack users by giving immediate error context.

## 🆕 New: In-App Support Reporting

- Added **Generate Support Report** in Settings (About section).
- Report includes:
  - `meta.json` (device/app/runtime metadata)
  - `prefs_snapshot.json` (safe settings snapshot)
  - `events.log` (app diagnostics breadcrumbs)
  - `last_crash.txt` (latest uncaught exception, if available)
- Added **Share Support Report** action with secure file sharing (`FileProvider`).
- Added **File Bug on GitHub** action using a prefilled bug template with labels `bug,needs-triage`.

## ♻️ Retention Policy

- Prevents report/log accumulation:
  - Max 10 support report archives
  - Max 20 MB total report storage
  - 14-day TTL for old reports
  - Rolling `events.log` capped at 1 MB

## 📥 Downloads

| Variant | Description |
|---------|-------------|
| app-universal-release.apk | Works on all devices |
| app-arm64-v8a-release.apk | Modern 64-bit devices |
| app-armeabi-v7a-release.apk | Older 32-bit devices |

## 💡 Upgrade Notes

Drop-in upgrade from v1.4.1. No data migration required.

---

# Release v1.4.1 - ARMv7 Compatibility Fix 🔧

## 🐛 Bug Fixes

### Fixed SIGBUS Crash on 32-bit ARMv7 Devices

- **Issue**: Native crash (SIGBUS, BUS_ADRALN) when loading INT8 ONNX models on 32-bit ARM devices
- **Root Cause**: Memory-mapped model loading caused unaligned memory access on ARMv7
- **Fix**: Architecture-aware model loading that uses byte array loading on 32-bit ARM to bypass mmap alignment issues
- **Impact**: INT8 models now load correctly on older 32-bit Android devices

See [ADR-005](docs/adr/ADR-005-sigbus-fix-armv7-int8-models.md) for technical details.

## 📥 Downloads

| Variant | Description |
|---------|-------------|
| app-universal-release.apk | Works on all devices |
| app-arm64-v8a-release.apk | Modern 64-bit devices |
| app-armeabi-v7a-release.apk | Older 32-bit devices (now fixed!) |

## 💡 Upgrade Notes

Drop-in upgrade from v1.4.0. No data migration required.

---

# Release v1.4.0 - Previous Release

(Previous release notes below)

---

# Release v1.2.0 - Adaptive Streaming Engine 🚀

## ⭐ What's New

### Adaptive Streaming Engine

- **Self-tuning buffer management** - Automatically measures device performance and adjusts buffer sizes
- **Parallel generation & decoding** - Uses Kotlin coroutines to run generation and decoding concurrently
- **Real-time performance tracking** - Monitors frame generation times and calculates optimal settings
- **Zero configuration required** - Works optimally on any device without manual tuning

### Performance Improvements

- **Reduced startup latency** - Faster devices get smaller initial buffers for quicker audio start
- **Smoother long-form playback** - Better buffer management prevents audio gaps on slower devices
- **Thermal throttling handling** - Continuously re-measures performance every 10 frames

### Documentation

- **Updated README** - Added detailed documentation of the adaptive streaming architecture
- **Mermaid diagrams** - Visual explanation of the parallel streaming pipeline

## 📥 Downloads

| Variant | Size | Description |
|---------|------|-------------|
| [app-universal-release.apk](https://github.com/siva-sub/NekoSpeak/releases/download/v1.2.0/app-universal-release.apk) | ~135MB | Works on all devices |
| [app-arm64-v8a-release.apk](https://github.com/siva-sub/NekoSpeak/releases/download/v1.2.0/app-arm64-v8a-release.apk) | ~88MB | Modern devices (Pixel, Samsung S-series) |
| [app-armeabi-v7a-release.apk](https://github.com/siva-sub/NekoSpeak/releases/download/v1.2.0/app-armeabi-v7a-release.apk) | ~82MB | Older/low-end devices |

## 🔧 Technical Details

### How Adaptive Streaming Works

1. **Performance Measurement**: Tracks average frame generation time (e.g., 117ms per frame)
2. **Ratio Calculation**: Compares generation speed vs playback speed (80ms per frame = 1.46 ratio)
3. **Buffer Tuning**: Adjusts initial buffer (8-30 frames), decode threshold, and reserve based on ratio

| Device Speed | Ratio | Initial Buffer | Decode Threshold |
|--------------|-------|----------------|------------------|
| Fast (realtime+) | ≤1.0 | 8 frames | 3 |
| Medium | ≤1.5 | 15 frames | 8 |
| Slow | >1.5 | 20+ frames | 10 |

### Known Limitations

- Very long sentences may still experience some choppiness on slower devices
- Runs on CPU-only ONNX inference (NNAPI/QNN not supported for transformer models)
- For smoothest experience on long texts, use Batch mode in settings

## 💡 Upgrade Notes

This note applies only to v1.1.0 → v1.2.0. For later versions, see the [signing and upgrade guide](docs/upgrade-verification.md).

---
**Full Changelog**: [v1.1.0...v1.2.0](https://github.com/siva-sub/NekoSpeak/compare/v1.1.0...v1.2.0)
