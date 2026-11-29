# Which models can use a reference voice?

**Android 1.5.6:** [Create a Phonon voice directly on the phone](phonon-on-phone.md) using the optional NekoSpeak experimental encoder. The publisher’s missing official speaker encoder and the older import-only workflow are distinct from this new option.

Open **Voices → Create or import a voice**. You can start here no matter which model is currently selected. If a model is missing, its button opens Downloads filtered to that model. Canceling the chooser does not switch your voice.

| Installed bank | What you can do in NekoSpeak |
|---|---|
| Pocket-TTS | Choose **Clone with Pocket**, then record a sample or import a WAV. After saving, tap **Use voice** to select it. Its own Mimi encoder runs locally. Select it for English read-aloud; enrollment does not add another language. |
| Reverb Q8 | Choose **Clone with Reverb → Record a sample** to use the same private microphone recorder as Pocket (3–10 seconds), or pick a mono 16-bit PCM WAV. Preview or retake the recording, then review its exact transcript before saving. The reference and transcript stay on the device. In **Voices by language**, pick the clone under the target language. The Q8 package includes the Higgs reference encoder and decoder; seven target languages are exposed. |
| Phonon Multilingual ONNX | **Create from a recording** or browse 102 Gradium presets. When recording, choose a reader language; the optional offline adapter approximates the speaker. |
| Phonon 40M English | **Create from a recording**, import a compatible Gradium voice file, or browse 37 English presets. |
| Kokoro, Kitten Nano/Mini, Paradee, Piper, Indic Tiny, Mithi, Supertonic 3 | These installed banks use learned voices, preset IDs or precomputed styles. None has a verified, distributed, local arbitrary-audio-to-voice encoder in this app. Choosing a Mithi speaker in several languages or a Supertonic style is not cloning. The separately named large Kitten model is not the installed Nano/Mini checkpoint. |

**What encoder is used?** The app’s optional NekoSpeak adapter learns to turn Pocket audio features into Phonon speaker conditioning; it is not Gradium’s unpublished speaker encoder. Existing Pocket `.bin` states and Reverb references are not interchangeable with Phonon voice files. No hosted cloning API is contacted.

**Hardware verification:** On the ARM64 OnePlus, an imported non-default [Easton Gradium voice](https://huggingface.co/gradium/phonon-voices/blob/0ee17205f254b5abc43b266c8a0f215565c352f7/voices/LMDIYE0Oa377Qh6Z.safetensors) and a locally enrolled Pocket fixture each read “We can hear the sound of the river.” A Reverb reference made from synthetic English speech read that new English sentence and a Spanish sentence. Independent local ASR recovered the requested words. This verifies requested content and routing, not a biometric speaker-similarity score. Android’s external reader also selected the saved Pocket clone.

**Consent and storage:** Use a recording only with the speaker’s permission. Select a custom Reverb or Phonon voice in Settings to remove the local copy and language aliases; the original user-picked file is not removed.

Sources: [Gradium runtime and encoding FAQ](https://github.com/gradium-ai/xn-ptts#can-i-fine-tune-phonon), [Transformers Phonon reference](https://huggingface.co/docs/transformers/main/model_doc/gradium_phonon_tts), [Gradium voice catalog](https://huggingface.co/gradium/phonon-voices), [Reverb model](https://huggingface.co/software-mansion/Reverb-TTS), [Reverb Q8](https://huggingface.co/JRufer/Reverb-TTS-GGUF), [Pocket](https://github.com/kyutai-labs/pocket-tts), [Kitten variants](https://github.com/KittenML/KittenTTS), [Supertonic style extraction](https://huggingface.co/Supertone/supertonic-3/discussions/10).
