# Android speech catalog: release and runtime decisions

| App option | What is installed | Voices and limits |
|---|---|---|
| Piper (32-bit default and fallback) | Bundled Amy graph 63,104,526 B + config 4,164 B; no first-run transfer | US English at 16 kHz. The offline catalog has 188 official voices in 62 locales plus legacy Tamil Valluvar. Thirty official graphs are multi-speaker; the engine supplies `sid=0`, not a person picker. Per-voice MODEL_CARDs, not the repository label, determine dataset rights. |
| Paradee v1.3 (ARM64 default) | Bundled config + INT8 graph: 8,464,606 B | Four English presets, two Hindi, one French, one Spanish; 24 kHz. The positional speaker index selects the language. Fixed presets, not cloning. Uses the app’s Misaki pronunciation and the model’s own vocabulary. |
| Kitten 2 Nano | 22,612,062 B: official English INT8 graph, v1 vocabulary, config and NPZ | Ten English presets (no Diana). Replaces the v0.8 selection; separate bank from Mini. Upstream offers eight language graphs and 37 presets in total; only the English pack is offered here. |
| Kitten 2 Mini | INT4 graph + English NPZ + config + vocabulary: 53,235,958 B | Eleven English presets, 24 kHz. Separate from v2 Nano. The upstream release has 118 presets across 16 banks; files for the other 15 languages are not installed or advertised as playable. English uses the app’s Misaki fallback, not a claim of bit-exact parity with upstream BART. |
| Phonon 40M English | User imports **75,092,305 B** of SHA-256-verified files; ARM64 generic CPU runtime (7,816,272 B before APK compression) | Default speaker, not necessarily Easton. Q8 because the v0.8.0 C loader only looks for Q8 or float weights. No reference encoder or speed setting. Model is gated and CC BY-NC 4.0; no model weights or HF credentials ship. Owner obtains the four files from Gradium and selects them together in Downloads. Additional preset embeddings from the separate upstream voice catalog are not installed. |
| Reverb | Reference listing, no download or synthesis | Sixteen published presets in seven languages. The actual companion repository **does** publish a 43,254,912-byte Vulkan FP16 decoder and an 83,713,796-byte XNNPACK decoder. Backbone (233,043,076 B), tokenizer (2,170,389 B), one 14,990-byte preset and smallest Android decoder give a 278,483,367-byte file floor. It still needs a matching ExecuTorch runtime, tokenizer, iterative sampler, normalization and validated device playback. No fake voice or silent fallback. Weights CC BY-NC 4.0; codec under separate Boson/Meta terms. |
| Kokoro v1.0 | On-demand established INT8 graph + voice pack, 120,575,669 B | Retained with all existing choices. The publisher’s v1.1-zh is a different English/Chinese voice inventory, **not** a drop-in v1.0 upgrade. ARM64 LiteRT packages are not inherently lighter or faster. |
| Pocket | English April 2026 five-graph ONNX export and original voice files (151,460,361 B including six WAVs; formerly 153,380,449 B for eight) | Retained for cloning. Model and recording licenses differ; Alba/Fantine/Eponine/Azelma CC BY, Marius/Javert CC0, Jean/Cosette CC BY-NC (not automatically fetched; existing recordings retained). Upstream’s newer October 7M ReFL PyTorch release is an interesting candidate, not a drop-in five-graph checkpoint. No speed comparison across unlike hardware. |

Moss Nano is no longer offered or accepted from other apps. Existing selections migrate to bundled Amy, without deleting models, references or recordings. Existing non-Moss selections are retained. Fresh 64-bit ARM installs start on bundled Paradee, the smallest verified graph. 32-bit installs start on the previously shipped Amy; both remain available offline for compatibility. This adds 8.46 MB of raw assets rather than silently removing the legacy offline fallback. Download bytes alone are not working-set size or latency.

For the subsequent physical OnePlus test, stock reader compatibility fix and updated build, see [physical reader validation](physical-reader-validation.md). The APK fingerprints below describe the earlier emulator-verified build.

### Verification and interpretation

Android 16/API 36 `sdk_gphone64_x86_64`, ARM64 APK under translation. Named `TextToSpeech` reader tests required a success terminal callback, a WAV header with the expected sampling rate, and nonzero PCM; a fallback to 16 kHz Amy cannot pass the 24 kHz assertions. Actual evidence:

- Paradee: US/UK English, French, Spanish and Hindi calls; real model and embedded voice IDs, not a mocked backend. Clean preference state (without a model extra) returned 24 kHz; existing Moss selections migrated to Amy.
- Kitten 2 Mini: English Eleanor, INT4, 24 kHz. Phonon: licensed Q8 checkpoint, bundled model default voice, 24 kHz. The local importer rejected duplicate files, published no partial install, and accepted the four correct files in reverse order.
- Piper: offline Amy returned 16 kHz; the new 9-speaker Afrikaans Google medium pair returned 22.05 kHz with `sid=0`. All 188 official index entries were checked for a matched graph/config/model-card triple; the other 187 were **not** each synthesized as part of the new Afrikaans test.
- Indicative single instrumentation durations (connection + initialization + synthesis + assertions, **not** throughput or a controlled comparison): US Paradee 12.1 s, Kitten 2 114.2 s, Phonon 17.1 s. English sentences differed. This is why optional Kitten is not the starter despite its compact INT4 weights. No physical ARMv7, device-fleet speed, intelligibility or battery claim.

For model acquisition use Downloads; selectable models are in Settings → Speech engine; Voices is scoped to the current engine. The Reverb card lists upstream preset names only and cannot issue a fake request.

### Build and release artifacts

Managed Gradle wrapper: `:core:test :data:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease -x :app:testCoverageReport`. Core/data host suites: 25 tests, no failures; no coverage percentage claimed.

| Managed verification question | Bounded answer |
|---|---|
| Do catalog contracts pass and do the app and device tests assemble? | Passed. |
| Do catalog tests and both Android variants build with the gated-import backend? | Initially failed on a missing Paradee loop brace; inspected and corrected, then passed. |
| Do both shipping APKs, the catalog tests, and the device tests build with the offline starter? | Passed. |
| Does the release reader smoke test APK assemble? | Passed. |

| Signed release | Bytes | SHA-256 |
|---|---:|---|
| ARM64 | 205,768,395 | `d1b528ce34a06ca76f2f6c1ebdf32ab0050de4d4d2f9d7c4d7324002dd87bcca` |
| ARMv7 | 185,457,062 | `10dc595985c2c45791b41e230675514f5f2f79a7941fbf56a8baed020c8a16d1` |

The actually installed, signed ARM64 release returned non-silent 24 kHz Paradee and 16 kHz Piper WAVs through the Android framework (2/2). Debug reference vectors, app preview and reader paths, file import, and the Downloads and onboarding UI checks passed. Managed workflow finish removed only wrapper-owned logs.

Both archives contain the pinned Paradee graph and Piper Amy; neither contains gated weights. Only the ARM64 split contains the Phonon native library. `tools/models/check_piper_catalog.py` validates all 188 rows offline.

### Primary sources

- [Pinned Piper catalog](https://huggingface.co/rhasspy/piper-voices/blob/613b6e5ad36ddca4e70e171957291483dc244d9f/voices.json) · [Amy model card](https://huggingface.co/rhasspy/piper-voices/blob/613b6e5ad36ddca4e70e171957291483dc244d9f/en/en_US/amy/low/MODEL_CARD).
- [Paradee](https://huggingface.co/sahilmahendrakar/Paradee-8M-v1.3/tree/b569f5efb789af5ba643a44af348427242ceb784) · [Kitten 2](https://huggingface.co/KittenML/kitten-tts-2-mini/tree/8e89ae2a718ee4bb893c67d67657e520e6112faf). Both publish Apache-2.0 weights. [Kitten 2 Nano](https://huggingface.co/KittenML/kitten-tts-2-nano/tree/0843ae614780b04e4260c91b601e374c4b81250d) also declares Apache-2.0.
- [Gradium weights](https://huggingface.co/gradium/phonon-40m-en/tree/bc7e8ae7e543a7a3e4604753e42fbda76ddf0781) · [Android runtime](https://github.com/gradium-ai/xn-ptts/tree/ece09255bee59e877e42ee50884a38ece8867738/android) · [separate voice catalog](https://huggingface.co/gradium/phonon-voices).
- [Reverb model](https://huggingface.co/software-mansion/Reverb-TTS/tree/d0dd065f2a7147ba6509007409200c802fe720b3) · [Reverb runtime](https://github.com/software-mansion-labs/Reverb-TTS) · [codec exports](https://huggingface.co/software-mansion/higgs-audio-v2-tokenizer-Reverb/tree/465d9a2270cc7226599387ace77c34c64b4291be/decoder) · [codec license](https://huggingface.co/bosonai/higgs-audio-v2-tokenizer/blob/main/LICENSE).
- [Kokoro v1.0](https://huggingface.co/hexgrad/Kokoro-82M) · [v1.1-zh](https://huggingface.co/hexgrad/Kokoro-82M-v1.1-zh) · [Pocket model](https://huggingface.co/kyutai/pocket-tts) · [ONNX export](https://huggingface.co/KevinAHM/pocket-tts-onnx/tree/58a6d00cf13d239b6748cb0769f35c580a8f606c) · [recording licenses](https://huggingface.co/kyutai/tts-voices/tree/323332d33f997de8394f24a193e1a76df720e01a).
