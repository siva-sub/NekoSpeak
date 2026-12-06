# MOSS-TTS-Nano Integration — IMPLEMENTED

## Status: ✅ Engine built (greedy + local_decoder + full codec_decode path)

`engine/moss/MossNanoEngine.kt` + `MossSupport.kt` are integrated, selectable as
the `moss_nano` model in `EngineFactory`, with download entries in
`ModelRepository`. Apache 2.0, 100M params, 20 languages, 48kHz stereo, voice
cloning via reference WAV.

## What's implemented (greedy path)

- **Repo**: <https://github.com/OpenMOSS/MOSS-TTS-Nano> (3.5K★, Apache 2.0)
- **Size**: 0.1B params (TTS) + ~20M (audio tokenizer) — ~400MB ONNX total
- **Languages**: 20 (zh, en, de, es, fr, ja, it, hu, ko, ru, fa, ar, pl, pt, cs, da, sv, el, tr, + more)
- **Audio**: 48kHz stereo, voice cloning via short reference clip
- **Inference**: pure autoregressive (Audio Tokenizer + LLM), CPU-friendly (4-core), streaming

## Why it's the right second engine after Supertonic

- Apache 2.0 (fully permissive — cleaner than Supertonic's OpenRAIL-M)
- Voice cloning (fills the Pocket-TTS niche with a smaller footprint)
- Official **Android ONNX example** in-repo (`examples/android_onnx_runtime`)
- Official **ONNX CPU export** (`OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX` + `MOSS-Audio-Tokenizer-Nano-ONNX`)

## Reference I/O contract (from `ort_cpu_runtime.py`)

More complex than Supertonic — **5+ ONNX sessions with KV-cache state**:

| Session | Purpose | Inputs | Outputs |
|---------|---------|--------|---------|
| `prefill` | Encode text + prompt audio prefix | `input_ids[1,seq,n_vq+1]`, `attention_mask[1,seq]` | `global_hidden`, `present_*` (KV cache) |
| `decode` | One autoregressive step | `input_ids`, `past_valid_lengths`, `past_*` (KV) | `global_hidden`, `present_*` |
| `local_decoder` | Per-frame token expansion | `global_hidden`, `text_token_id`, `audio_prefix_token_ids` | `text_logits`, `audio_logits` |
| `local_cached_step` | KV-cached local step (faster) | `global_hidden`, token ids, `step_type`, `past_*` | logits + `local_present_*` |
| `codec_encode` | Reference audio → prompt codes | `waveform`, `input_lengths` | `audio_codes` |
| `codec_decode` / `codec_decode_step` | Codes → audio (full / streaming) | `audio_codes`, `audio_code_lengths` + streaming state | `audio`, `audio_lengths` |

Sampling: greedy / fixed-sample / full-sample modes. `n_vq=16` RVQ codebooks. EOS detection via `audio_assistant_slot_token_id`.

## Integration steps (next-turn build)

1. **`MossNanoEngine.kt`** (~1000 LOC) implementing `TtsEngine`:
   - Load 5 sessions via `OnnxRuntimeManager` (SIGBUS-safe keys: `moss-prefill`, `moss-decode`, `moss-local-decoder`, `moss-codec-encode`, `moss-codec-decode`)
   - Port `OrtCpuRuntime.generate_audio_frames` + `CodecStreamingDecodeSession` to Kotlin with numpy→FloatArray/IntArray
   - SentencePiece tokenizer: reuse `PocketTokenizer` parsing logic (same protobuf format)
   - Streaming: port `_resolve_stream_decode_frame_budget` adaptive decode budget
2. **Voice cloning**: `codec_encode` a reference WAV → prompt codes (mirrors Pocket's mimi_encoder path; reuse `PocketTtsEngine.loadAudioFile`)
3. **ModelRepository entry**: `MOSS-TTS-Nano-100M-ONNX` + `MOSS-Audio-Tokenizer-Nano-ONNX` files
4. **EngineFactory**: `selectedModel == "moss_nano" -> MossNanoEngine(context)`
5. **Text normalization**: WeTextProcessing is Python-only; use NekoSpeak's existing `SentenceBuffer` + `Phonemizer` normalization as a fallback (quality slightly lower for zh numbers)

## Known porting risks

- **KV-cache state plumbing** is the hard part: `prefill`/`decode` exchange `present_*`/`past_*` tensors by name (listed in `tts_meta["onnx"]["prefill_output_names"]`). Must read the manifest JSON to resolve names dynamically.
- **Sampling math**: `_sample_from_scores` (top-k/top-p/temperature) needs a careful port; greedy mode is simplest to start.
- **WeTextProcessing** (pynini-based) cannot run on Android — use language-agnostic `normalize_tts_text` rules or accept slightly lower zh numeric accuracy.

## Deferred to next turn

Full `MossNanoEngine.kt` build. Building it half-way risks the OmniVoice mistake (advertised-but-broken). The contract above is sufficient to implement it correctly in one focused follow-up.
