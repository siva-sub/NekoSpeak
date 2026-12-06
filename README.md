<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="128" height="128" alt="NekoSpeak: a white cat with a speech waveform on purple">
</p>

# NekoSpeak

[![Release: v1.5.9](screenshots/badges/release.svg)](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.9) [![Android 8.0 or newer](screenshots/badges/android.svg)](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.9) [![Kotlin 2.4.21](screenshots/badges/kotlin.svg)](https://github.com/siva-sub/NekoSpeak/blob/v1.5.9/gradle/libs.versions.toml) [![ONNX Runtime 1.27.0](screenshots/badges/onnx.svg)](https://github.com/siva-sub/NekoSpeak/blob/v1.5.9/gradle/libs.versions.toml) [![App code: MIT](screenshots/badges/license.svg)](https://github.com/siva-sub/NekoSpeak/blob/v1.5.9/LICENSE)

[![Download APKs](screenshots/badges/download.svg)](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.9)

Read a selection, a book or a document aloud through Android’s text-to-speech service. Speech is generated on the device. The starter voices work offline; additional models and voices require a one-time download. No account or cloud synthesis service is required.

[Reader setup](#start-reading) · [Screenshots](#screenshots) · [Guides](docs/README.md) · [Release notes](docs/RELEASE_NOTES.md)

**Install NekoSpeak 1.5.9 (Android 8.0+):** [ARM64 / ARMv8 (`arm64-v8a`)](https://github.com/siva-sub/NekoSpeak/releases/download/v1.5.9/NekoSpeak-1.5.9-arm64.apk) · [32-bit ARM (`armeabi-v7a`)](https://github.com/siva-sub/NekoSpeak/releases/download/v1.5.9/NekoSpeak-1.5.9-armeabi-v7a.apk) · [Universal](https://github.com/siva-sub/NekoSpeak/releases/download/v1.5.9/NekoSpeak-1.5.9-universal.apk). Use ARM64 for most modern phones, ARMv7 for a 32-bit Android system, or Universal if you’re unsure which ARM version you have. All three install the same app; pick one.

The universal APK includes both ARM variants; it does not make ARM64-only models such as Reverb run on 32-bit Android. The [ARMv7 model-loading crash](https://github.com/siva-sub/NekoSpeak/issues/3) is still unverified on hardware. [Release notes and checksums](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.9).

**Updating?** The APK uses the stable v1.4.2 signing certificate. The GitHub v1.5.0 prerelease used a different key. **Do not uninstall to force an update**: doing so can erase downloaded models and local voices. See [upgrade compatibility](docs/upgrade-verification.md).

**What changed in 1.5.9:** Reader apps can now bind directly to the speech engine without a system-only permission. Install over 1.5.8 to keep downloaded models and saved voices.

## 🎯 Motivation

This project was born from two key inspirations:

1. **Accessibility and Custom Voices** - While watching **Ahren Belisle**, a non-verbal stand-up comedian with cerebral palsy who uses a text-to-speech app on his phone to deliver his comedy routines, I was struck by how powerful TTS technology can be as a voice for those who need it. It made me wonder about custom voices and how high-quality, expressive TTS could be a life-changing quality-of-life improvement for many people.

2. **Natural Audiobook Reading** - I wanted to read books from my **MoonReader** app and have them sound somewhat natural without relying on cloud-based services.

The first and foremost consideration was **fully offline functionality** - no internet required, no data sent anywhere, complete privacy.

Optional model packs need a one-time download. Reading, recording and voice creation do not send your text or audio to a server.

> **Future Plans**: Newer models like **Qwen 3-TTS** are very promising, and I plan to experiment with quantized ONNX versions if they become available. The goal is always to maintain offline-first functionality.

## Start reading

1. In Android’s **Text-to-speech output** settings, select **NekoSpeak** as the preferred engine. Readers can also choose a voice independently. In **ReadEra**, start **Read aloud**, tap the gear → **Voice**, and set the **Document language** (for example, English). Scroll past the Google voices and choose a voice labelled **NekoSpeak**, such as `af_heart` for US English.
2. Use **Downloads** for optional model banks, **Settings → Speech engine** to pick your main model, then **Voices** to choose and preview a speaker.
3. For system **Read aloud**, open **Voices → Voices by language**. Leave a language on Automatic or save an installed model **and** voice for it. Pausing or removing an override does not change your main voice.
4. For mixed-language text, **Keep the speaker consistent** prefers an installed multilingual preset where possible. **Match and compare voices** lets you hear a reference and a candidate before saving. A matching voice type is a catalog hint, not a measured acoustic match.

A single selection such as `Upcoming Events (நாட்காட்டி)` can use English and Tamil even when the phone’s language is English. For Arabic → English → Spanish, one Supertonic preset can read all three. A reader may submit separate requests for separate sentences; very short phrases in related languages can be ambiguous. See [Read aloud behavior](docs/refactor/models/automatic-read-aloud.md).

## Which model should I use?

| Model or bank | Availability | What to choose it for |
|---|---|---|
| Piper | Amy Low bundled; community voices downloadable individually | Small offline reader; each voice has its own language, model card and sample rate. |
| Paradee 8M v1.3 | Bundled | Compact presets for English, Hindi, French and Spanish. Language follows the preset. |
| Mithi Tiny / Edge / Flash | Tiny bundled; Edge and Flash optional | Named multilingual speakers for English and ten Indian languages. Tiny has two speakers; Edge and Flash have ten. Prefer native script. |
| Indic Tiny TTS | Twelve separately installed banks | Two presets per language bank. A similar voice name in a different bank does not establish that it is the same speaker. |
| Kokoro v1.0 | Optional graph and voice pack | Select a voice for the language you want, including Mandarin. Installation of a phonemizer by itself does not install a voice. |
| Supertonic 3 | Optional, 401 MB; 64-bit | Ten presets across 31 languages. Uses the [official FP32 weights](https://huggingface.co/Supertone/supertonic-3); Chinese and Tamil need a different bank. |
| KittenTTS 2 Nano / Mini | Separate optional English banks | English only in this app. Nano and Mini have different speaker inventories. |
| Pocket-TTS | Optional | English speech and local voice cloning. Only enroll recordings you have permission to use; a clone does not automatically become multilingual. |
| Phonon 40M English | Optional, about 75 MB; ARM64 | Default speaker, 37 English presets or a compatible Gradium voice-file import. |
| Phonon 40M Multilingual ONNX | Optional FP32 CPU model, about 194 MiB | English, French, German, Spanish and Portuguese; five starter speakers and 102 catalog choices in total. [Model, voices and license](docs/phonon-voice-library.md). |
| Reverb-TTS Q8 | Optional, about 875 MB; ARM64, Android 9+ | Sixteen presets in seven languages, plus local cloning from WAV and matching transcript. CPU generation can be slow; try a short preview before choosing it for a book. |

**Basic offline voice** is a fallback, not another neural bank. Pronunciation components such as Libtashkeel and Misaki BART are not voices. The app no longer offers OmniVoice or MOSS Nano. See the [Mithi, Indic, Reverb and Phonon notes](docs/refactor/models/indic-mithi-reverb.md) and [Supertonic model details](docs/refactor/models/supertonic-3-reader.md) for downloads, limitations and licenses.

**Use your own voice:** In **Voices → Create or import a voice**, choose **Pocket** for English recording or **Reverb** for multilingual recording with a transcript. Phonon supports [presets and compatible voice files](docs/phonon-voice-library.md), not cloning from a recording. [Voice guide](docs/model-voice-cloning.md).

[Voice and model settings](docs/model-settings.md) · [All guides and test reports](docs/README.md).

## Handset benchmark

On a OnePlus CPH2663 running Android 16, all **24 speech banks** rendered non-silent audio. Each case ran three times, then again with bank order reversed. These are medians of the warm runs, not cold startup or Bluetooth playback times. RTF below 1 means synthesis was faster than the generated audio.

| Model (English unless noted) | Time to first audio | Real-time factor |
|---|---:|---:|
| Phonon 40M English | 113 ms | 0.23 |
| [Phonon 40M Multilingual ONNX](docs/benchmarks/phonon-multilingual-handset.md) | 729–949 ms (language medians) | 0.28–0.34 |
| Piper Amy | 230 ms | 0.08 |
| Kokoro | 3.73 s | 1.16 |
| Pocket, corrected voice conditioning | 4.75 s | 2.22 |
| Reverb Q8 | 16.95 s | 6.18 |

[All 24 banks, warm ranges, first requests and raw measurements](docs/benchmarks/handset-catalog/) · [Kokoro multilingual audio checks](docs/benchmarks/handset-catalog/kokoro-audio.md). Pocket initially returned the wrong words despite producing audio; the corrected implementation prepends the required voice-conditioning token.

## Screenshots

| Choose and preview a voice | Set a reading language | Browse Phonon voices |
|---|---|---|
| <a href="screenshots/voice-selection.png"><img src="screenshots/voice-selection.png" width="220" alt="Voice selector with a Create or import a voice button"></a> | <a href="screenshots/read-aloud-arabic.png"><img src="screenshots/read-aloud-arabic.png" width="220" alt="Arabic reading-language settings and a suggested Supertonic voice"></a> | <a href="screenshots/phonon-multilingual-voices.png"><img src="screenshots/phonon-multilingual-voices.png" width="220" alt="Phonon voice library filtered to Iker, Spanish (Spain)"></a> |

[See the full Android screenshot gallery](screenshots/README.md).

## How cloning works

Pocket and Reverb accept recordings; each uses its own voice representation. Phonon uses precomputed voices. Its recording-based enrollment experiment was withdrawn because it did not reliably reproduce the speaker.

```mermaid
flowchart TD
  Mic[Record or choose a WAV] --> P[Pocket: local Mimi encoder]
  P --> E[Saved Pocket speaker embedding]
  Mic --> R[Reverb: review exact transcript]
  R --> H[Private WAV and transcript: Higgs encoder at synthesis]
  G[Import authorized Gradium voice file] --> F[Phonon: validate speaker latents or embedding]
  E --> V[Installed model and voice inventory]
  H --> V
  F --> V
  V --> L[Per-language reader choice]
  L --> T[Selected engine generates speech locally]
```

[Enrollment, language limits, deletion and hardware checks](docs/model-voice-cloning.md).

## Build and architecture

`main` is the canonical Android source branch, including Paradee. To build the published 1.5.9 version, check out the [v1.5.9 tag](https://github.com/siva-sub/NekoSpeak/tree/v1.5.9). The [release page](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.9) has the APKs and checksums.

Open the project in Android Studio with the Android SDK and NDK installed. Build the `app` module. The Android-facing modules include `app`, `service`, `engines`, `data`, `audio` and `core`. See the [technical deep dive](docs/TECHNICAL_DEEP_DIVE.md) and [architecture decisions](docs/adr/).

Release signing is optional for local debug builds. To sign a release with your own key, set `NEKOSPEAK_KEYSTORE`, `NEKOSPEAK_KEY_ALIAS`, `NEKOSPEAK_STORE_PASSWORD` and `NEKOSPEAK_KEY_PASSWORD` outside Git. Do not share a signing key or its credentials.

## Credits & Acknowledgements

Thank you to everyone who contributed models, voices, Android code, documentation, bug reports and device tests. In particular, thanks to the readers who reported missing sentences and broken downloads, and to the OnePlus tester who tested playback and identified the Phonon speaker-likeness failure.

* Thanks to [Gradium](https://huggingface.co/gradium) for Phonon and the voice catalog, [melser](https://huggingface.co/melser/phonon-40m-multilingual-onnx) for the multilingual ONNX export, and [eustlb](https://huggingface.co/eustlb/pocket-tts-audio-tokenizer) for publishing the Pocket audio encoder. The retired Phonon experiment was independent of Gradium.

* Thanks to [Supertone](https://huggingface.co/Supertone/supertonic-3), [sahilmahendrakar](https://huggingface.co/sahilmahendrakar/Paradee-8M-v1.3), [Sulabh Katiyar](https://huggingface.co/collections/sulabhkatiyar/indic-tiny-tts-models), and the [Mithi team](https://huggingface.co/Oomni) for their speech models; to [Software Mansion AI Labs](https://huggingface.co/software-mansion/Reverb-TTS) for Reverb, and [JRufer](https://huggingface.co/JRufer/Reverb-TTS-GGUF) for its GGUF conversion. See the [model-specific credits and licenses](app/src/main/assets/licenses).
* Thanks to [guan-tends (#27)](https://github.com/siva-sub/NekoSpeak/pull/27) and [psthi (#26)](https://github.com/siva-sub/NekoSpeak/pull/26) for investigating the Pocket download and installation paths.
* **[Pocket-TTS (Original Model)](https://github.com/kyutai-labs/pocket-tts)**
  * Thanks to **Kyutai Labs** for the original Pocket-TTS model and default voices.
* **[Pocket-TTS ONNX Export](https://github.com/KevinAHM/pocket-tts-onnx-export)** & **[Models](https://huggingface.co/KevinAHM/pocket-tts-onnx)**
  * Thanks to **KevinAHM** for the ONNX export tool and reference implementation that made this Android port possible.
* **[Celebrity Voice Dataset](https://huggingface.co/datasets/sdialog/voices-celebrities)**
  * Thanks to **sdialog** for the celebrity voice samples used for voice cloning.
* **[Kokoro-ONNX](https://github.com/thewh1teagle/kokoro-onnx)**
  * Thanks to [thewh1teagle](https://github.com/thewh1teagle) for the inspiration and ONNX export work.
* **[KittenTTS](https://github.com/KittenML/KittenTTS)**
  * Thanks to the KittenML team for their work on efficient TTS architectures.
* **[Piper](https://github.com/rhasspy/piper)** & **[Piper Voices](https://huggingface.co/rhasspy/piper-voices)**
  * Thanks to the Rhasspy team for the amazing Piper architecture and the massive collection of high-quality voices.
* **[Piper Tamil Voice (Valluvar)](https://huggingface.co/datasets/Jeyaram-K/piper-tamil-voice)**
  * Special thanks to **Jeyaram-K** for training and providing the high-quality Tamil "Valluvar" model.
* **[Misaki](https://github.com/hexgrad/misaki)**
  * G2P logic faithfully ported from this excellent library, including Japanese, Chinese, Korean, Vietnamese, and Hebrew modules with full dictionary support.
* **[vocoloco_tts](https://github.com/Magkino/vocoloco_tts)**
  * SentenceBuffer and DurationEstimator patterns ported for improved text chunking and audio duration estimation.
* **[Espeak-NG](https://github.com/espeak-ng/espeak-ng)**
  * The backbone of multilingual phonemization.

## License

**NekoSpeak** is licensed under the **MIT License**.

> **Note**: While the NekoSpeak application code is MIT, it bundles dependencies with their own licenses:
>
> * **Espeak-NG**: GPL v3.0
> * **Models and voice recordings**: each has its own terms. Examples include BigScience Open RAIL-M (Supertonic 3), CC BY 4.0 (Indic Tiny), and CC BY-NC 4.0 (Phonon and Reverb). Check each model and voice card before redistribution or commercial use.

## Author

Developed by **Sivasubramanian Ramanathan**

* [LinkedIn](https://www.linkedin.com/in/sivasub987/)
* [Website](https://sivasub.com/)
