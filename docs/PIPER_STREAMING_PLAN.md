# Piper Streaming / RT Optimizations (Issue #7)

## Request

<https://github.com/siva-sub/NekoSpeak/issues/7>

Implement the Sonata-nvda "Piper RT" optimizations:

1. Streaming / chunked output (low latency for long sentences, screen-reader use).
2. Splitting `model.onnx` into `encoder.onnx` + `decoder.onnx`.
3. Quantizing part of the model (fp8 was mentioned).

## TL;DR feasibility

| Optimization | Feasible on-device? | Blocker |
|---|---|---|
| Streaming + encoder/decoder split | ✅ Code is easy | **Need streaming-split ONNX voices**, which rhasspy/piper-voices does **not** publish. Must be re-exported from training checkpoints. |
| fp8 quantization | ❌ Not on mobile | ONNX Runtime Android has no fp8 path; mobile quant is int8 dynamic. Out of scope. |

**Conclusion:** This is mostly a *model supply* problem, not an app-code problem. The
NekoSpeak-side engine class is straightforward (it mirrors what `KokoroEngine`
already does). The hard part is producing and hosting streaming-split Piper voices
under a license compatible with NekoSpeak's MIT.

## How the upstream streaming split works

The streaming architecture was merged into Piper (PR rhasspy/piper#255 by @mush42,
merged 2024-04-24). The exporter `piper_train.export_onnx_streaming` splits the VITS
model into two ONNX files:

```
Encoder (run ONCE per utterance):                Decoder (run per chunk):
  enc_p, duration predictor, z_p                   flow(reverse=True), dec
  inputs:  input, input_lengths, scales[, sid]     inputs: z, y_mask[, g]
  outputs: z, y_mask[, g]                          output: audio
```

- Encoder RTF ≈ **0.01** (negligible). It produces the full-latent `z` + `y_mask`.
- The latent is sliced into chunks of `chunk_size` mel frames (≈ `chunk_size * 256`
  audio samples) with `chunk_padding` frames of overlap on each side to avoid
  decoding artifacts at boundaries.
- The decoder runs per chunk → audio is trimmed of the padding → streamed out.
- First-chunk latency ≈ encoder time + one decoder chunk (tens of ms), vs.
  sentence-level Piper today which must run the whole utterance before any audio.

Reference inference: `src/python/piper_train/infer_onnx_streaming.py`.

## Why we can't just "turn it on"

1. **You cannot split an existing combined `model.onnx`.** The split must be done
   from the original PyTorch **training checkpoint** (`.ckpt`) via
   `export_onnx_streaming.py`. NekoSpeak downloads the pre-built *combined* voices
   from `rhasspy/piper-voices`, which only ships the non-streaming `model.onnx`.
2. **rhasspy/piper-voices does not publish streaming-split voices.**
3. **Licensing:** @mush42's `sonata` engine + its hosted RT voices are **GPL v2**,
   which is incompatible with NekoSpeak's MIT license for bundling. Any streaming
   voices we ship must be re-exported from the same upstream Piper checkpoints
   (which permit this) and hosted on a permissive license.

## Phased plan

### Phase 0 — Trivial win already shipped (no model work)

- **Sentence-level streaming** is already implemented: `PiperEngine` synthesizes
  per-sentence via `SentenceBuffer` and streams each sentence's audio immediately.
- **Piper thread fix** (this changeset): Piper now uses the user's CPU thread count
  (was hardcoded to 1), which removes the worst UI-lag complaint (#11 part 2).
- These two together address the *perceptible* Piper lag for most users without any
  model-export work. ✅ Done.

### Phase 1 — Build a streaming-split export pipeline (no app change yet)

- Stand up a small Python job (GitHub Action) that, for a curated set of popular
  Piper voices (e.g. the bundled Amy Low + top community voices), downloads the
  upstream `.ckpt`, runs `piper_train.export_onnx_streaming`, and publishes
  `encoder.onnx` + `decoder.onnx` to a NekoSpeak-owned release / HuggingFace repo
  under a permissive notice (models keep their upstream license; the *split* is a
  mechanical transform).
- Validates encoder/decoder shapes against `infer_onnx_streaming.py`.

### Phase 2 — Add a `PiperStreamingEngine` in the app

- New `engine.piper.PiperStreamingEngine` implementing `TtsEngine`, mirroring
  `KokoroEngine`'s coroutine + channel pattern:
  - One coroutine runs the **encoder** once → full `z` + `y_mask`.
  - A decoder coroutine slices `z` into chunks (default `chunk_size=45`,
    `chunk_padding=10` mel frames, matching the reference) and runs the **decoder**
    per chunk, trimming padding, feeding audio to `TtsAudioSink`.
- Voice metadata gains a `streaming: bool` flag; `PiperEngine` is kept as the
  fallback for non-split voices. `EngineFactory` picks the streaming variant when
  `encoder.onnx` + `decoder.onnx` are present.
- Reuse `OnnxRuntimeManager` (SIGBUS-safe, session cache), `SynthesisCallbackPipeline`.
- Unit + instrumented tests using a tiny test voice.

### Phase 3 — Optional: mobile quantization

- Apply **dynamic int8** quantization to the decoder (the heavy part) via
  `onnxruntime.quantization.quantize_dynamic`. fp8 is not available on mobile ORT.
- Benchmark RTF before/after; keep fp32 encoder (it's already ~0.01 RTF).

## What is explicitly out of scope

- **fp8 quantization** — no mobile ORT support; skip.
- **Re-exporting every Piper voice** — only the popular subset in Phase 1.
- **RKNN/NPU backends** — separate investigation (see ADR-001/002/004; not viable for
  these model architectures today).

## Recommendation

Ship Phase 0 now (already in this changeset). Pursue Phase 1+2 as a follow-up
milestone once a model-hosting decision is made, because the gating work is
producing permissively-hostable streaming-split voices, not app code.
