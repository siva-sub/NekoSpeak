# NekoSpeak

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="NekoSpeak app icon" width="96" height="96">

[![GitHub release](https://img.shields.io/github/v/release/siva-sub/NekoSpeak)](https://github.com/siva-sub/NekoSpeak/releases) · Android 8.0+ · On-device text to speech

Read a selection, a book or a document aloud through Android’s text-to-speech service. Speech is generated on the device. The starter voices work offline; additional models and voices require a one-time download. No account or cloud synthesis service is required.

**Install:** choose an APK from [GitHub Releases](https://github.com/siva-sub/NekoSpeak/releases). Use `arm64-v8a` for a modern ARM64 phone; choose the universal APK if you are unsure. The stable v1.4.2 and the GitHub v1.5.0 prerelease use different signing certificates. **Do not uninstall to force an update**: this can erase models and clones. See [which upgrades Android accepts](docs/upgrade-verification.md). The catalog and settings described below are for this checkout; older published APKs can differ.

## Start reading

1. In Android’s **Text-to-speech output** settings, select **NekoSpeak** as the preferred engine. Some readers also have their own engine selector.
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
| Phonon 40M English | Optional, about 75 MB; ARM64 | Default speaker, 37 downloadable English voices, and local Gradium voice-file import. |
| Phonon 40M Multilingual ONNX | Optional FP32 CPU model, about 194 MiB | English, French, German, Spanish and Portuguese; five starter speakers and 102 catalog choices in total. [Model, voices and license](docs/phonon-voice-library.md). |
| Reverb-TTS Q8 | Optional, about 875 MB; ARM64, Android 9+ | Sixteen presets in seven languages, plus local cloning from WAV and matching transcript. CPU generation can be slow; try a short preview before choosing it for a book. |

**Basic offline voice** is a fallback, not another neural bank. Pronunciation components such as Libtashkeel and Misaki BART are not voices. The app no longer offers OmniVoice or MOSS Nano. See the [Mithi, Indic, Reverb and Phonon notes](docs/refactor/models/indic-mithi-reverb.md) and [Supertonic model details](docs/refactor/models/supertonic-3-reader.md) for downloads, limitations and licenses.

**Use your own voice:** Open **Voices → Create or import a voice**. Choose **Pocket** for English recording, **Reverb** for multilingual recording with a transcript, or **Phonon → Create from a recording** to [encode a voice on the phone](docs/phonon-on-phone.md) with the optional experimental encoder. Existing Gradium voice-file import is still available. [Step-by-step instructions](docs/model-voice-cloning.md). In the **1.5.7 source**, Phonon can record or import up to two minutes; shorter samples still work. The handset tests used a short reference, and the two-minute limit was verified separately in automated tests.

[Why some voices had a loud high-pitched ending, and what changed](docs/benchmarks/handset-catalog/audio-tail.md).

**Configuration:** [Model-specific controls and voice selection](docs/model-settings.md).

## Handset benchmark

On a OnePlus CPH2663 running Android 16, all **24 speech banks** rendered non-silent audio. Each case ran three times, then again with bank order reversed. These are medians of the warm runs, not cold startup or Bluetooth playback times. RTF below 1 means synthesis was faster than the generated audio.

| English fixture | Time to first audio | Real-time factor |
|---|---:|---:|
| Phonon 40M English | 113 ms | 0.23 |
| [Phonon 40M Multilingual ONNX](docs/benchmarks/phonon-multilingual-handset.md) | 729–949 ms (language medians) | 0.28–0.34 |
| Piper Amy | 230 ms | 0.08 |
| Kokoro | 3.73 s | 1.16 |
| Pocket, corrected voice conditioning | 4.75 s | 2.22 |
| Reverb Q8 | 16.95 s | 6.18 |

[All 24 banks, warm ranges, first requests and raw measurements](docs/benchmarks/handset-catalog/) · [Kokoro multilingual audio checks](docs/benchmarks/handset-catalog/kokoro-audio.md). Pocket initially returned the wrong words despite producing audio; the corrected implementation prepends the required voice-conditioning token.

## Screenshots

These are Android device captures, not mockups. Tap an image to enlarge it. OEM system menus may look different.

| 1 · Onboarding: pick a reading language | 2 · Choose a speaker |
|---|---|
| <a href="screenshots/onboarding.png"><img src="screenshots/onboarding.png" width="240" alt="Onboarding step one: English reading language and installed models"></a> | <a href="screenshots/onboarding-speaker.png"><img src="screenshots/onboarding-speaker.png" width="240" alt="Onboarding step two: English Reverb speakers"></a> |

| Voice selection and preview | Settings: current engine and voice |
|---|---|
| <a href="screenshots/voice-selection.png"><img src="screenshots/voice-selection.png" width="240" alt="Filter and preview voices in the Voices screen"></a> | <a href="screenshots/settings-overview.png"><img src="screenshots/settings-overview.png" width="240" alt="Speech settings showing the selected Reverb engine and clone controls"></a> |

| Downloads: installed and optional models | Android: set the preferred TTS engine |
|---|---|
| <a href="screenshots/voice-downloader.png"><img src="screenshots/voice-downloader.png" width="240" alt="Downloads screen showing installed models and their license information"></a> | <a href="screenshots/android-tts-selection.png"><img src="screenshots/android-tts-selection.png" width="240" alt="Android text-to-speech settings with NekoSpeak as the preferred engine"></a> |

| Select text → Read aloud | Android Accessibility reads the selection |
|---|---|
| <a href="screenshots/android-selection-menu.png"><img src="screenshots/android-selection-menu.png" width="240" alt="Selected text with the Android Read aloud action"></a> | <a href="screenshots/system-read-aloud.png"><img src="screenshots/system-read-aloud.png" width="240" alt="Android accessibility playback controls reading the English and Tamil heading"></a> |

| Override one reading language | Compare two speakers before saving |
|---|---|
| <a href="screenshots/read-aloud-arabic.png"><img src="screenshots/read-aloud-arabic.png" width="240" alt="Arabic read-aloud recommendation and override"></a> | <a href="screenshots/voice-comparison.png"><img src="screenshots/voice-comparison.png" width="240" alt="Reference audition and candidate voice filters"></a> |

| Choose a cloning method | Pocket: record or import |
|---|---|
| <a href="screenshots/custom-voice-chooser.png"><img src="screenshots/custom-voice-chooser.png" width="240" alt="Pocket, Reverb and Phonon actions in the Create or import a voice sheet"></a> | <a href="screenshots/pocket-clone-options.png"><img src="screenshots/pocket-clone-options.png" width="240" alt="Pocket voice cloning choices: record a sample or import a WAV"></a> |

| Phonon: import an existing voice | Reverb: record or choose a sample, then check the words |
|---|---|
| <a href="screenshots/phonon-import.png"><img src="screenshots/phonon-import.png" width="240" alt="Phonon Gradium voice-file import with no microphone option"></a> | <a href="screenshots/reverb-clone.png"><img src="screenshots/reverb-clone.png" width="240" alt="Reverb recorder, WAV picker and reference transcript"></a> |

| Shared microphone recorder |
|---|
| <a href="screenshots/clone-recorder.png"><img src="screenshots/clone-recorder.png" width="240" alt="Shared recorder showing the Reverb reference passage"></a> |

[See the multilingual Phonon library filtered to Spanish speaker Iker](screenshots/phonon-multilingual-voices.png).

## How cloning works

Pocket, Reverb and Phonon can use the same private recorder, **not** the same voice representation. The optional [on-device Phonon encoder](docs/phonon-on-phone.md) turns a recording into a private voice file without uploading it. Its [public model mirror](https://huggingface.co/sivasub987/nekospeak-phonon-offline) requires no login. The [trained adapter](docs/benchmarks/phonon-trained-adapter.md) approximates a voice; speaker identity is not guaranteed.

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

Open the project in Android Studio with the Android SDK and NDK installed. Build the `app` module. The Android-facing modules include `app`, `service`, `engines`, `data`, `audio` and `core`. See the [technical deep dive](TECHNICAL_DEEP_DIVE.md) and [architecture decisions](docs/adr/).

Release signing is optional for local debug builds. To sign a release with your own key, set `NEKOSPEAK_KEYSTORE`, `NEKOSPEAK_KEY_ALIAS`, `NEKOSPEAK_STORE_PASSWORD` and `NEKOSPEAK_KEY_PASSWORD` outside Git. Do not share a signing key or its credentials.

## 🎯 Motivation

This project was born from two key inspirations:

1. **Accessibility and Custom Voices** - While watching **Ahren Belisle**, a non-verbal stand-up comedian with cerebral palsy who uses a text-to-speech app on his phone to deliver his comedy routines, I was struck by how powerful TTS technology can be as a voice for those who need it. It made me wonder about custom voices and how high-quality, expressive TTS could be a life-changing quality-of-life improvement for many people.

2. **Natural Audiobook Reading** - I wanted to read books from my **MoonReader** app and have them sound somewhat natural without relying on cloud-based services.

The first and foremost consideration was **fully offline functionality** - no internet required, no data sent anywhere, complete privacy.

Optional model packs need a one-time download. Reading, recording and voice creation do not send your text or audio to a server.

> **Future Plans**: Newer models like **Qwen 3-TTS** are very promising, and I plan to experiment with quantized ONNX versions if they become available. The goal is always to maintain offline-first functionality.

## Credits & Acknowledgements

Thank you to everyone who contributed models, voices, Android code, documentation, bug reports and device tests. In particular, thanks to the readers who reported missing sentences and broken downloads, and to the OnePlus tester who confirmed offline cloning and explained why longer recordings matter.

* Thanks to [Gradium](https://huggingface.co/gradium) for Phonon and the voice catalog, [melser](https://huggingface.co/melser/phonon-40m-multilingual-onnx) for the multilingual ONNX export, and [eustlb](https://huggingface.co/eustlb/pocket-tts-audio-tokenizer) for publishing the Pocket audio encoder. The experimental Pocket-to-Phonon adapter is NekoSpeak’s, not an official Gradium encoder.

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
