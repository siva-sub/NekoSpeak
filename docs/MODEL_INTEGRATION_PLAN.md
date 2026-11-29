# Additive model integration plan

Decision: [ADR-006](adr/ADR-006-additive-model-backends.md). All seven bundles are in
scope (Inflect Nano v2 was subsequently requested). Existing ONNX backends stay unchanged. An unchecked task is not shipped
support; no skeleton engine or download card counts as implementation.

## Source pins (inspected 2026-09-23)

| Bundle | Hugging Face revision | Contract / known limits |
|---|---|---|
| [Inflect Nano v2](https://huggingface.co/litert-community/Inflect-Nano-v2) | `5c184d02d4d1a7aacfa1e54f791f1e495cf52124` | English, fixed male voice, 24 kHz VITS. FP32 text encoder + decoder (~16MB); flow is FP16-sensitive. Raw eSpeak frontend, host duration/latent sampling and overlap-discard streaming. Pinned, not implemented or exposed. |
| [Matcha](https://huggingface.co/litert-community/Matcha-TTS) | `143eb4236e8c81ea6849ede31f7f088ea2393cfa` | English LJSpeech, 22050 Hz, four graphs; 256 text positions including interspersed blanks, 512 mel frames. Dictionary + neural OOV G2P, length regulation, Euler integration. Decoder CPU until target-device GPU parity. |
| [Kokoro LiteRT](https://huggingface.co/litert-community/Kokoro-82M) | `5c76448fb5ba1c1ab1908ee881dbbaae634542af` | Preview, free-text predictor/prosody/vocoder (~364 MB). 128 token / 512 frame buckets. Host excitation STFT and output iSTFT; reuse verified misaki and correct voice style indexing. Single 338 MB graph is a fixed demo, not production free-text. |
| [Qwen3 Base LiteRT](https://huggingface.co/litert-community/Qwen3-TTS-12Hz-0.6B-Base) | `528cca7d2ddf6f5c1e1127f24a7f8786f80fa6e8` | Talker + MTP + codec + tables/tokenizer/speaker embedding. Custom host decode loop, not LiteRT-LM chat. Check tensor signatures for each optimized graph variant. x-vector conditioning is not complete on-device voice enrollment. |
| [VibeVoice](https://huggingface.co/mlboydaisuke/VibeVoice-Realtime-0.5B-LiteRT) | `05c7f292daaf90e014255959aac5d452ba5ae07d` | Four graphs + embeddings/glue/prompt KV, ~3.18 GB. Single-speaker English; no on-device cloning. Host BPE/KV/DPM-Solver++/EOS. CPU decoder required by reported GPU miscompute. Model name does not promise real-time device speed. |
| [Arm CustomVoice](https://huggingface.co/Arm/qwen3-tts-0-6b-custom-voice-mix-precision) | `193726246bc3df42f3a83c97280b1a4dcb6a9803` | GGUF talker/code predictor/decoder core, LiteRT heads and pre/post codec, ONNX embeddings, preset voices. Compute Flow runtime is not included in model repo. Verify GGUF architecture/tensor compatibility, not just format. |
| [Arm Base](https://huggingface.co/Arm/qwen3-tts-0-6b-base-mix-precision) | `c62c16b5e7130db5a7ad2076e9fd87edd42f32ac` | Different graph boundaries from CustomVoice; adds reference-audio/tokenizer stages and `spk_encoder.pte`. Requires a proven execution path for each component. |

Reference code pins:

- `google-ai-edge/litert-samples@bf92263bf81487ddeaf2d3ef5cc6d6caa9973f14`:
  `samples/litert/text_to_speech/` and `samples/litert/text_to_speech_lm/`.
  The Qwen Android example is now on main; earlier advice pointing only to a fork
  branch was outdated.
- `john-rocky/LiteRT-Models@6f90427ca2784b50ef9b9b7556aeecddd9748d70`:
  `kokoro/` and `vibevoice/`. Validate implementation/asset contracts rather than
  copying demo truncation or Activity lifecycle assumptions.
- `ggml-org/llama.cpp@94256114c229674ef96e76eb2dea596e65b43818`:
  `docs/android.md`, `docs/build.md`, `conversion/qwen3tts.py`, `src/models/qwen3tts.cpp`.
  Qwen3TTS architecture support exists, but compatibility with Arm's *separate*
  exported components remains an independent check.

## Ordered tasks and acceptance

### M0 — Protect the baseline and establish evidence

- [x] Read ADR-001–005, preserve their historical findings, agree additive rollout.
- [x] Resolve native header warning against real environment: active LSP 0 errors;
  `clangd --check=app/src/main/cpp/openjtalk_wrapper.c --log=error` exited 0.
- [x] Identify exact upstream revisions and full reference implementations.
- [x] Pin selected artifacts by revision, size and digest in `tools/models/models.lock.json`;
  exclude alternative/demo graphs. All eight selected Matcha artifacts verified on
  host and attached device; other bundles are pinned, not yet downloaded/tested.
- [x] Host staging: `.part` promotion requires exact size/hash, including small
  sidecars. `python3 -m unittest discover -s tools/models -p 'test_*.py' -v` passes
  11 offline cases covering truncation/resume, ignored/invalid ranges, HTTP errors,
  corruption and interruption. See [staging guide](../tools/models/README.md).
- [x] Repair production redirect/resume/atomic-file/small-JSON handling: 8 JVM
  regressions pass, all 7 current catalog models install on the phone, and all 53
  installed file sizes match upstream. See `TASKLIST.md` P9.
- [ ] Production low-storage/corrupt legacy installs and digest-pinned app installs
  remain separate gates; existing files are not retroactively hash-verified.
- [ ] Run existing JVM/native/device regression tests with fresh artifacts.

### M1 — Kotlin structure and runtime boundary

**Toolchain prerequisite (owner approved):** LiteRT 2.2.0 carries Kotlin 2.3
metadata. Kotlin/Compose compiler 2.3.21 + AGP 8.13.2 replace the incompatible
2.0.0/8.7.0 pairing; retain Gradle 9.2 and JVM 17 bytecode. A Java adapter was
tried, failed at the same module-metadata check, and removed. No metadata bypass.
Full JVM and minified release builds passed the initial toolchain gate. LiteRT's
transitive lifecycle dependencies resolve Compose core 1.9.0; both app/test BOMs
are aligned to 2025.08.00 (core 1.9.0, Material3 1.3.2). Device UI validation is in
progress; see ADR-006 for scope and compatibility sources.

- [ ] Keep existing suspend engine boundary; isolate family algorithms from native
  graph resources and Android Context. No detached scope or generic graph framework.
- [ ] Add pinned LiteRT dependency only for an actual executable pipeline. Verify
  arm64 runtime packaging, min SDK and existing ARMv7 APK compatibility.
- [ ] Unit-test pure host math; instrument graph I/O shapes, cancellation and cleanup.
- [ ] Keep a single source for each backend's artifact paths; avoid parallel path
  lists in downloader, engine and UI. New experimental bundles remain undiscoverable
  in normal model UI until their release gates pass.

### M2 — Matcha (first complete vertical slice)

**Implementation status:** Kotlin pipeline ran on-device: seeded repeatability,
finite/non-silent PCM, request cancellation, sink rejection and reinitialization
passed. The independent host CPU oracle matches 70,656 samples at 22050 Hz,
correlation **0.9999999567**, relative RMSE **0.0003343**. This is one English
fixture, not general intelligibility, GPU, memory or performance certification.
Evidence: `.cache/model-integration/evidence/matcha-device-test.txt` and
`matcha-reference.json`. The production catalog/factory remain unchanged. Live device identity: `<device-serial>`, CPH2663, Android 16,
`ro.soc.model=SM7675` (earlier Snapdragon 8 Elite assumptions were incorrect).
CPU baseline first; do not transfer SME2 or Pixel-device benchmarks to this phone.

- [ ] Faithful config/dictionary/neural G2P, embedding and mask preparation.
- [ ] Duration/length regulator, time embeddings, ten-step Euler ODE, denormalize,
  vocoder, trimming; reject non-finite results. Fixed seed for parity tests.
- [ ] Split oversized text AND duration overflow; never silently clamp away words.
- [ ] Adapt to `TtsEngine`, explicit initialization/release, caller-owned cancellation
  and sink backpressure; 22050 Hz and only its actual voice/language exposed.
- [ ] Download pinned bundle; device CPU baseline; independently test GPU placement
  and synchronized readback, compare audio, then choose placement from evidence.
- [ ] Publish catalog/factory/voice UI only after device gate.

### M2b — Inflect Nano v2 (new requested bundle)

- [x] Pin the FP32 encoder/decoder and frontend sources. Exclude FP16 and alternate
  static decoder from the baseline lock; the original six bundles are unchanged.
- [ ] Reproduce eSpeak/VITS symbols and host duration/latent expansion from the
  pinned frontend; do not reuse Kokoro's Misaki token IDs.
- [ ] Implement full and overlap-discard streaming paths with seeded oracle checks.
- [ ] Device audio, cancellation/restart, memory/RTF and licensing before UI exposure.

### M3 — Qwen3-TTS Base (LiteRT)

- [ ] Port official BPE with its tokenizer fixtures and bounded NPY/mmap tables.
- [ ] Prompt/language/speaker assembly; prefill; talker sampling + code predictor;
  KV lifecycle; EOS and generation limits; codec PCM.
- [ ] Test reference graphs before fast talker/MTP/split-codec variants. Document
  numerical differences and all cache positions/shapes.
- [ ] Separate playback with a supplied speaker embedding from on-device speaker
  enrollment. Implement actual encoder/ICL requirements before claiming cloning.
- [ ] Long input chunking, stop/restart and resource tests; device parity/timings;
  only then catalog and voice-picker integration.

### M4 — Kokoro LiteRT

- [ ] Reuse shipping misaki frontend and style data; validate token/pad/style row
  contract against reference, not the sample's substitute dictionary.
- [ ] Three-graph host alignment, masked excitation STFT, iSTFT overlap-add.
- [ ] Split token and predicted-frame overflow without dropping text.
- [ ] Device audio/parity against existing Kokoro ONNX; cold/warm memory and speed.
- [ ] Separate model ID only; do not replace `kokoro_v1.0` or promise acceleration.

### M5 — VibeVoice LiteRT

- [ ] Pin tokenizer files from the reference repo (not present in HF model bundle).
- [ ] Port BPE, mmap embedding/glue/prompt cache, both LM caches, DPM-Solver++, EOS,
  overlap/context handling and convolutional decoder.
- [ ] Enforce 384-position/cache limits with tested chunk policy, no silent wrap.
- [ ] CPU reference first; decoder stays CPU; separately validate GPU LM/head if used.
- [ ] Single supplied Emma voice/English only, no cloning capability flag.
- [ ] Device waveform, stream cancellation/restart, peak RAM and RTF before UI.

### M6 — Arm Qwen3-TTS CustomVoice and Base

- [ ] Inspect GGUF metadata and names against pinned llama.cpp loader; attempt load
  of each component on host and Android. Record mismatch as a blocker if present.
- [ ] NDK arm64 portable CPU build: `GGML_NATIVE=OFF`, `GGML_OPENMP=OFF`,
  `GGML_LLAMAFILE=OFF`, `LLAMA_OPENSSL=OFF`; optional KleidiAI with runtime dispatch.
  Android guide example uses API 28; don't silently raise existing app min SDK 26.
- [ ] Reproduce manifest pipeline tensor-by-tensor across GGUF/LiteRT/ORT, including
  group ordering, sampling, positions, codec chunk boundaries and speaker IDs.
- [ ] Base: reference-audio resampling/features, tokenizer encoder, speaker PTE
  runtime and conditioning. No placeholder speaker vector or synthetic PCM.
- [ ] If Compute Flow-specific architecture/SDK is necessary, document exact missing
  API/artifact and request access; do not claim stock llama.cpp substitutes for it.
- [ ] JNI buffers/ownership, cancellation and release tests. Verify PCM parity and
  actual device speed for both bundles before UI release.

### M7 — Consolidation

- [ ] Full JVM + targeted instrumented runs, release build/shrinker and ABI checks.
- [ ] Offline install/synthesis; cancellation/retry during download, low storage,
  interrupted app launch, long text, missing/corrupt model, engine switching.
- [ ] Correctly labeled CPU/GPU/NPU numbers, graph readback, audio duration, first
  chunk, peak PSS, thermal state; retain results and known limits per backend.
- [ ] License notices, model source links, ADR/task-list/architecture-map reconcile.

## Existing work not erased by this plan

The MOSS/all-model download defect is device-verified fixed. English phonemization
performance/parity, remaining G2P review findings and Pocket PR synthesis integration
keep their own verification requirements. A model URL returning 200 on the host is not a successful device
install. Existing uncommitted native/G2P/onboarding fixes must be preserved.
