# ADR-006: Additive, evidence-gated model backends

**Status:** Accepted for implementation; model release gates remain open.
**Date:** 2026-09-23
**Decision maker:** @siva-sub (explicitly selected additive backends).

## Decision

Keep existing ONNX engines, model IDs, voice IDs and preferences unchanged. Add
independent backends for the six requested model bundles:

- `litert-community/Matcha-TTS`
- `litert-community/Kokoro-82M` (free-text three-graph pipeline, not the fixed demo)
- `litert-community/Qwen3-TTS-12Hz-0.6B-Base`
- `mlboydaisuke/VibeVoice-Realtime-0.5B-LiteRT`
- `Arm/qwen3-tts-0-6b-custom-voice-mix-precision`
- `Arm/qwen3-tts-0-6b-base-mix-precision`

LiteRT `CompiledModel` executes compatible TFLite graphs. LiteRT-LM is a different
orchestration API; its support for text Qwen models does not establish support for
Qwen3-TTS generation. Arm's GGUF components require an architecture-compatible
GGML execution path, not merely a library capable of reading GGUF. Prove the
specific files load and produce reference outputs before integrating JNI. Follow
[llama.cpp's Android NDK guide](https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md),
using a pinned source revision, portable CPU baseline and runtime feature dispatch.
Do not globally enable SME2 or assume this device has it. Arm Base additionally
contains an ExecuTorch speaker encoder; its implementation/access requirements are
an explicit gate, not silently substituted with another model.

This revisits ADR-004 **only for these upstream-exported bundles**. It does not
reverse the Pocket-TTS experiment, enable NNAPI/QNN for existing engines, promise
acceleration, or mandate migrating ONNX models. No default changes on published
benchmarks from other devices. Preserve ADR-005 for all ONNX sessions.

## Build toolchain follow-up

The owner approved a coordinated toolchain upgrade after two real builds rejected
LiteRT 2.2.0's Kotlin 2.3 module metadata under the existing Kotlin 2.0.0 compiler.
A Java adapter did not bypass the module-level check and was removed. Do not use
`-Xskip-metadata-version-check`, strip dependency metadata, or silently downgrade
LiteRT to hide this incompatibility.

Pin Kotlin and its Compose compiler plugin together at **2.3.21**, AGP at
**8.13.2**, retain Gradle **9.2.0** and Java **17** bytecode. No Compose BOM,
coroutines, ONNX Runtime, SDK-level or existing model-ID changes accompany this
upgrade. Validation uses JDK 21, in-process/non-incremental compilation and one
worker (see the prior cache-corruption findings). Full JVM regressions, fresh
debug/test APKs, release R8 and device regressions remain required.

References: [Kotlin's compatibility table](https://kotlinlang.org/docs/gradle-configure-project.html)
(KGP 2.3.20–2.3.21 supports Gradle through 9.3 and AGP through 9.0),
[AGP 8.13.2](https://developer.android.com/build/releases/agp-8-13-0-release-notes)
explicitly supplies Kotlin-2.3-compatible R8 8.13.19.

## Kotlin ownership and lifetime

- Keep `TtsEngine.synthesize(request, sink)` as the suspend boundary. The caller
  owns the Job, completion and failure; no repository/engine-owned detached jobs.
- Model-specific algorithms live in `engine/<family>/`; runtime handles stay at
  leaves. Pure duration, sampling, tokenization and DSP logic must be JVM-testable.
- Share only demonstrated duplicated behavior. No universal inference framework,
  speculative platform layer, KMP migration or broad package shuffle.
- Model metadata owns identity, exact artifact requirements and capability limits;
  downloading owns transport/integrity, not inference or UI. IDs remain stable.
- Serialize initialization, synthesis and release around native resources. Check
  cancellation between native calls and before audio delivery; preserve
  `CancellationException`. A single native invocation may finish before stopping.
- Close buffers and sessions on success, initialization failure and cancellation.
  GPU thread affinity must be respected before enabling GPU placement.
- Closed enums/sealed outcomes use exhaustive `when`; external model IDs retain
  an explicit unsupported outcome rather than silently selecting another engine.

## Release gate

A backend is not advertised or selectable until fresh APK/device evidence proves:

1. Verified artifacts, correct tensor signatures and frontend/voice contracts.
2. Arbitrary text yields finite, non-silent, intelligible PCM at the declared rate.
3. Long text is split without silent truncation; unsupported input fails clearly.
4. Stop, coroutine cancellation, sink backpressure, repeated use and release work.
5. Reference parity and cold/warm latency, first audio, peak memory and thermal
   context are recorded on the attached device. GPU/NPU correctness is separate
   from successful compilation and includes synchronized output readback.
6. Existing engines and ARMv7 APKs still build and run; new backends may be arm64
   only without changing old-device behavior.

## Alternatives rejected

Replacing Kokoro ONNX immediately would exchange a working backend for a preview
with fixed buckets and substantial host DSP. Adding download/UI entries before
inference works repeats the OmniVoice failure. A generic chat JNI binding cannot
stand in for a speech model's frame/codebook/codec pipeline.

Implementation sequence, verified upstream revisions and open gates:
[model integration plan](../MODEL_INTEGRATION_PLAN.md).
