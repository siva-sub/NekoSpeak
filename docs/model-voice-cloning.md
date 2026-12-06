# Which models can use a reference voice?

Open **Voices → Create or import a voice**. You can start here no matter which model is currently selected. If a model is missing, its button opens Downloads filtered to that model. Canceling the chooser does not switch your voice.

| Installed bank | What you can do in NekoSpeak |
|---|---|
| Pocket-TTS | Choose **Clone with Pocket**, then record a sample or import a WAV. After saving, tap **Use voice** to select it. Its own Mimi encoder runs locally. Select it for English read-aloud; enrollment does not add another language. |
| Reverb Q8 | Choose **Clone with Reverb → Record a sample** to use the same private microphone recorder as Pocket (3–10 seconds), or pick a mono 16-bit PCM WAV. Preview or retake the recording, then review its exact transcript before saving. The reference and transcript stay on the device. In **Voices by language**, pick the clone under the target language. The Q8 package includes the Higgs reference encoder and decoder; seven target languages are exposed. |
| Phonon Multilingual ONNX | Browse 102 Gradium presets or use an existing saved voice. |
| Phonon 40M English | Import a compatible Gradium voice file or browse 37 English presets. |
| Kokoro, Kitten Nano/Mini, Paradee, Piper, Indic Tiny, Mithi, Supertonic 3 | These installed banks use learned voices, preset IDs or precomputed styles. None has a verified, distributed, local arbitrary-audio-to-voice encoder in this app. Choosing a Mithi speaker in several languages or a Supertonic style is not cloning. The separately named large Kitten model is not the installed Nano/Mini checkpoint. |

Phonon recording-based enrollment was withdrawn: it did not reliably reproduce the speaker. Previously published 1.5.7 APKs may still display the retired option; use presets or an existing compatible voice file instead.

A Pocket voice, a Reverb reference and a Phonon voice file are different formats.

**Hardware verification:** On the ARM64 OnePlus, an imported non-default [Easton Gradium voice](https://huggingface.co/gradium/phonon-voices/blob/0ee17205f254b5abc43b266c8a0f215565c352f7/voices/LMDIYE0Oa377Qh6Z.safetensors) and a locally enrolled Pocket fixture each read “We can hear the sound of the river.” A Reverb reference made from synthetic English speech read that new English sentence and a Spanish sentence. Independent local ASR recovered the requested words. This verifies requested content and routing, not a biometric speaker-similarity score. Android’s external reader also selected the saved Pocket clone.

**Consent and storage:** Use a recording only with the speaker’s permission. In 1.5.8, open **Voices** for the model, tap the trash icon on the saved voice’s card, then confirm **Delete**. You do not need to select the voice first. Reverb language variants share one recording and are removed together. An original WAV you picked outside the app is not deleted. In the public 1.5.7 build, select a custom Phonon or Reverb voice in **Settings** and use **Remove this custom voice** instead.

Sources: [Gradium runtime and encoding FAQ](https://github.com/gradium-ai/xn-ptts#can-i-fine-tune-phonon), [Transformers Phonon reference](https://huggingface.co/docs/transformers/main/model_doc/gradium_phonon_tts), [Gradium voice catalog](https://huggingface.co/gradium/phonon-voices), [Reverb model](https://huggingface.co/software-mansion/Reverb-TTS), [Reverb Q8](https://huggingface.co/JRufer/Reverb-TTS-GGUF), [Pocket](https://github.com/kyutai-labs/pocket-tts), [Kitten variants](https://github.com/KittenML/KittenTTS), [Supertonic style extraction](https://huggingface.co/Supertone/supertonic-3/discussions/10).
