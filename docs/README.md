# NekoSpeak guides

These guides describe [NekoSpeak 1.5.9 for Android](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.9). Before replacing an older installation, read the [upgrade and signing notes](upgrade-verification.md).

| I want to… | Guide |
|---|---|
| Set up an Android reader | [Getting started](../README.md#start-reading) · [Android screenshots](../screenshots/README.md) |
| Pick a language, model or speaker | [Model settings](model-settings.md) · [Per-language reader choices](refactor/models/automatic-read-aloud.md) |
| Use my own voice | [Pocket and Reverb recording](model-voice-cloning.md) · [Phonon presets and file import](phonon-voice-library.md) |
| Find a Phonon preset | [Use the voice library](phonon-voice-library.md) · [Browse all 102 presets](phonon-voices-index.md) |

[Release notes](RELEASE_NOTES.md) · [Technical deep dive](TECHNICAL_DEEP_DIVE.md) · [Development task list](TASKLIST.md) · [Presentation and social assets](media/)

## Evidence and development

- [Handset benchmarks](benchmarks/handset-catalog/README.md): time to first audio, real-time factor and test conditions. Non-silent output alone does not establish correct pronunciation.
- [Android reader validation](refactor/models/physical-reader-validation.md), [Kokoro language checks](benchmarks/handset-catalog/kokoro-audio.md), and [audio-tail diagnosis](benchmarks/handset-catalog/audio-tail.md).
- [Issue evidence and open questions](github-issue-triage.md) · [Architecture decisions](adr/README.md). Historical reports describe the version tested, not necessarily the current interface.
