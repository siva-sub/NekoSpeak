# Kitten 2 Nano: handset speech verification

The app replaces its old v0.8 Nano catalog entry with [KittenML/kitten-tts-2-nano](https://huggingface.co/KittenML/kitten-tts-2-nano/tree/0843ae614780b04e4260c91b601e374c4b81250d) (Apache-2.0). English-only installation: original INT8 graph **17,364,795 bytes**, bank **5,224,846**, config **21,108**, vocabulary **1,313**; total **22,612,062 bytes**. The publisher’s default is INT8, distinct from Mini’s INT4 and from the old Nano graph. Existing v0.8 weights are not deleted or relabeled as v2. Saved old-Nano selections migrate to Nano 2/Eleanor; download the new bank before first use. Mini remains separate.

## Why the check changed
The original v0.8 request on this phone timed out on an explicit file request. A separate normal saved-engine request returned a 16 kHz file, consistent with the bundled Piper fallback, not a successful Kitten result. Neither is accepted here as old Nano speech. Mini’s earlier nonzero PCM check also did not establish intelligibility.

## Method
OnePlus CPH2663, Android 16/API 36, native ARM64. Three written sentences, the same for every preset. Each sample was synthesized via Android’s public reader API with no per-request model or voice override; preferences in an isolated install selected the bank. Each must produce a successful framework terminal result and mono 24 kHz PCM WAV. A separate ordinary `speak` / `setVoice` test checked the Nano preset inventory and queued playback. No microphone, desktop TTS or externally generated “reference audio” was substituted.

Independent offline evaluation: [Systran/faster-whisper-small.en](https://huggingface.co/Systran/faster-whisper-small.en/tree/d1d751a5f8271d482d14ca55d9e2deeebbae577f), CPU INT8, faster-whisper 1.1.1 / CTranslate2 4.5.0. Model SHA-256 `62b2a45b05ee59acb4a5341b33ee35e041395d378d418a18acfe4c9e768ee37a`. Lossless PCM resampled to 16 kHz for ASR, English, beam 5, temperature zero, independent clips, no prompt, hotwords, or reference text. Case and punctuation do not count as word errors. This checks the words, not human-rated naturalness, speaker identity, names or arbitrary long-form fidelity.

Sentences:
1. The blue train stops at the station.
2. Please bring three red apples to the kitchen.
3. I left my keys on the table by the window.

Before the final frontend adjustments, Nano 2 Eleanor, Nano 2 Danny, Mini Eleanor and Paradee control each matched all 25 reference words. English uses NekoSpeak’s native Misaki frontend with the release-specific Kitten folds and token wrapper. It is not a claim of complete parity with upstream normalization, its CMU/BART fallback, or all languages.

## Final results
The clean download and old-selection migration passed on the phone. With the final frontend, **Nano Eleanor, Nano Danny and Mini Eleanor each matched 25/25 words (3/3 sentences)**. On the minified signed shipping APK, real onboarding downloaded Nano, confirmed “KittenTTS 2 Nano · Eleanor”, and saved the selection. An external Android reader explicitly bound to that package, enumerated ten voices and spoke two queued items (`en-SG`, first PCM 1,163 ms). Direct, unprompted transcription of all three independently recorded shipping WAVs also matched 25/25. No per-request model/voice override was used for these WAVs. The phone’s original preferred engine was not changed.

[Listen to three handset clips](kitten-2-listen.wav), in order: signed Nano/Eleanor (train); Nano/Danny (apples); Mini/Eleanor (keys). Only half-second silences were added between clips; PCM unmodified.

Release ARM64 APK SHA-256: `7d68a9d8d0233dafbcb8aca86ccfd6c02141dbbf6fb212902b8805a94bdf6573`. QA ARM64 APK SHA-256: `286ed30658d3c0cb2d754f8b5f96581baae0220de4c4b9f071c1218e3ed75ee8`.

Original WAV SHA-256 (prior to combining clips):
```text
shipping-nano-eleanor sample-0.wav 9a7090b018c990ba66a25902c3afcb2e8d1cfdecdd883421f2a8100511d229d1
shipping-nano-eleanor sample-1.wav 754e4e69ec3a54563a606e42ad932b3c3896f08a58b322607828ad1c38e27980
shipping-nano-eleanor sample-2.wav f48a4e34466c7efc5210b3268273348f9e9ce8cd1f2af3a2c864a84e370fa641
final-nano-danny sample-0.wav 1e856171831f025d4d2351753e098d8c9020d6ea8e73147f714a18cf610cb0fa
final-nano-danny sample-1.wav 622f13764fba58618bb7369a298a13d9e674715c53953ce51b479d77b96fb034
final-nano-danny sample-2.wav 515c86c62c7890ec7053b143184ea384b9dda9aa238bf3ed9f7f82e29a669b93
final-mini sample-0.wav 0ff0ad37a81500972b8f436ce94522716335f8b31789f773e379a60ea1e0ffd1
final-mini sample-1.wav 792b7b59c80e1951845a6a69aa96c8b6add575081ec89e9a073c159fc1623436
final-mini sample-2.wav 9d72cf162165307db8cf2386bfa9bc28bd2224feb9674bf4bb6f0d11e58c2f1f
```
