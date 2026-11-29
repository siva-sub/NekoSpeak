<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="128" height="128" alt="NekoSpeak: a white cat with a speech waveform on purple">
</p>

# NekoSpeak

[![Release: v1.5.8](screenshots/badges/release.svg)](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.8) [![Android 8.0 or newer](screenshots/badges/android.svg)](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.8) [![Kotlin 2.4.21](screenshots/badges/kotlin.svg)](https://github.com/siva-sub/NekoSpeak/blob/v1.5.8/gradle/libs.versions.toml) [![ONNX Runtime 1.27.0](screenshots/badges/onnx.svg)](https://github.com/siva-sub/NekoSpeak/blob/v1.5.8/gradle/libs.versions.toml) [![App code: MIT](screenshots/badges/license.svg)](https://github.com/siva-sub/NekoSpeak/blob/v1.5.8/LICENSE)

[![Download APKs](screenshots/badges/download.svg)](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.8)

Read a selection, a book or a document aloud through Android’s text-to-speech service. Speech is generated on the device. The starter voices work offline; additional models and voices require a one-time download. No account or cloud synthesis service is required.

**Install NekoSpeak 1.5.8 (Android 8.0+):** [ARM64 / ARMv8 (`arm64-v8a`)](https://github.com/siva-sub/NekoSpeak/releases/download/v1.5.8/NekoSpeak-1.5.8-arm64.apk) · [32-bit ARM (`armeabi-v7a`)](https://github.com/siva-sub/NekoSpeak/releases/download/v1.5.8/NekoSpeak-1.5.8-armeabi-v7a.apk) · [Universal](https://github.com/siva-sub/NekoSpeak/releases/download/v1.5.8/NekoSpeak-1.5.8-universal.apk). Use ARM64 for most modern phones, ARMv7 for a 32-bit Android system, or Universal if you’re unsure which ARM version you have. All three install the same app; pick one.

The universal APK includes both ARM variants; it does not make ARM64-only models such as Reverb run on 32-bit Android. The [ARMv7 model-loading crash](https://github.com/siva-sub/NekoSpeak/issues/3) is still unverified on hardware. [Release notes and checksums](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.8).

**Updating?** The APK uses the stable v1.4.2 signing certificate. The GitHub v1.5.0 prerelease used a different key. **Do not uninstall to force an update**: doing so can erase downloaded models and local voices. See [upgrade compatibility](https://github.com/siva-sub/NekoSpeak/blob/v1.5.8/docs/upgrade-verification.md).

**What changed in 1.5.8:** Phonon uses preset or previously saved voices; the English model also imports compatible Gradium voice files. Recording-based Phonon enrollment is gone. Opening the update removes the retired encoder without deleting saved voices. Pocket and Reverb still support recording.

## 🎯 Motivation

This project was born from two key inspirations:

1. **Accessibility and Custom Voices** - While watching **Ahren Belisle**, a non-verbal stand-up comedian with cerebral palsy who uses a text-to-speech app on his phone to deliver his comedy routines, I was struck by how powerful TTS technology can be as a voice for those who need it. It made me wonder about custom voices and how high-quality, expressive TTS could be a life-changing quality-of-life improvement for many people.

2. **Natural Audiobook Reading** - I wanted to read books from my **MoonReader** app and have them sound somewhat natural without relying on cloud-based services.

The first and foremost consideration was **fully offline functionality** - no internet required, no data sent anywhere, complete privacy.

Optional model packs need a one-time download. Reading, recording and voice creation do not send your text or audio to a server.

> **Future Plans**: Newer models like **Qwen 3-TTS** are very promising, and I plan to experiment with quantized ONNX versions if they become available. The goal is always to maintain offline-first functionality.

## Start reading

1. In Android’s **Text-to-speech output** settings, select **NekoSpeak** as the preferred engine.
2. Open **Downloads** for optional models, then **Voices** to choose and preview a speaker.
3. For a recording-based voice, use Pocket or Reverb. For Phonon, choose a preset or import a compatible Gradium voice file in the English model. The experimental Phonon encoder did not reliably reproduce the speaker and is no longer supported.

[Current user guide](https://github.com/siva-sub/NekoSpeak/blob/fix/all-github-issues/README.md) · [Phonon voice guide](https://github.com/siva-sub/NekoSpeak/blob/fix/all-github-issues/docs/phonon-voice-library.md) · [Screenshots](screenshots/README.md)

## Screenshots

| Choose and preview a voice | Set a reading language | Browse Phonon voices |
|---|---|---|
| <a href="screenshots/voice-selection.png"><img src="screenshots/voice-selection.png" width="220" alt="Voice selector with a Create or import a voice button"></a> | <a href="screenshots/read-aloud-arabic.png"><img src="screenshots/read-aloud-arabic.png" width="220" alt="Arabic reading-language settings and a suggested Supertonic voice"></a> | <a href="screenshots/phonon-multilingual-voices.png"><img src="screenshots/phonon-multilingual-voices.png" width="220" alt="Phonon voice library filtered to Iker, Spanish (Spain)"></a> |

[See the full Android screenshot gallery](screenshots/README.md).

## Release checks and earlier benchmarks

[1.5.8 upgrade checks](https://github.com/siva-sub/NekoSpeak/blob/v1.5.8/docs/upgrade-verification.md): all three release APKs passed signature and version checks. The ARM64 OnePlus also passed an in-place QA update and tests for voice selection, deletion, and preview errors.

For earlier performance measurements, see the [ARM64 vs. universal starter benchmark](https://github.com/siva-sub/NekoSpeak/blob/v1.5.8/docs/benchmarks/oneplus-157-starters/README.md) and the [24-model catalog](https://github.com/siva-sub/NekoSpeak/blob/v1.5.8/docs/benchmarks/handset-catalog/README.md). These timings were not remeasured for 1.5.8.

## Build the release

Use the [tagged 1.5.8 source](https://github.com/siva-sub/NekoSpeak/tree/v1.5.8) to build this release, rather than assuming `main` contains the same code.

## Credits & Acknowledgements

Thank you to everyone who contributed models, voices, Android code, documentation, bug reports and device tests. In particular, thanks to the readers who reported missing sentences and broken downloads, and to the OnePlus tester who tested playback and identified the Phonon speaker-likeness failure.

* Thanks to [Gradium](https://huggingface.co/gradium) for Phonon and the voice catalog, [melser](https://huggingface.co/melser/phonon-40m-multilingual-onnx) for the multilingual ONNX export, and [eustlb](https://huggingface.co/eustlb/pocket-tts-audio-tokenizer) for publishing the Pocket audio encoder. The retired Phonon experiment was independent of Gradium.

* Thanks to [Supertone](https://huggingface.co/Supertone/supertonic-3), [sahilmahendrakar](https://huggingface.co/sahilmahendrakar/Paradee-8M-v1.3), [Sulabh Katiyar](https://huggingface.co/collections/sulabhkatiyar/indic-tiny-tts-models), and the [Mithi team](https://huggingface.co/Oomni) for their speech models; to [Software Mansion AI Labs](https://huggingface.co/software-mansion/Reverb-TTS) for Reverb, and [JRufer](https://huggingface.co/JRufer/Reverb-TTS-GGUF) for its GGUF conversion. See the [model-specific credits and licenses](https://github.com/siva-sub/NekoSpeak/tree/v1.5.8/app/src/main/assets/licenses).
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
