# Configure speech on Android

**Android 1.5.6:** [Create a Phonon voice directly on the phone](phonon-on-phone.md) using the optional NekoSpeak experimental encoder. The publisher’s missing official speaker encoder and the older import-only workflow are distinct from this new option.

**Settings → Speech engine** selects the default model. **Voices** lists that model’s speakers. **Settings → Read aloud → Voices by language** separately saves one model and speaker per reading language. A reader can request its own speech rate; the app’s preview rate is not a system-wide override.

| Model | Controls and limits |
|---|---|
| Piper | Choose an installed graph/voice. Preview speed and CPU threads are available. A graph’s locale determines what it can read; changing thread count does not add a language. |
| Paradee | Eight named presets spanning English, Hindi, French and Spanish; preview speed. |
| Kitten 2 Nano / Mini | Separate English voice banks; preview speed and CPU budget (up to four inference threads). |
| Kokoro | Choose from the embeddings in the installed pack. Preview speed, CPU threads, token buffer, and Auto / Streaming / Batch modes are under the speech controls. Vietnamese dialect choice is shown only for a Vietnamese voice, not for a stock pack lacking one. |
| Supertonic 3 | Ten named presets with per-language aliases. Advanced controls: CPU threads and denoising steps. Auto adapts to device speed; more steps trade time for extra refinement. |
| Mithi Tiny / Edge / Flash | Pick a named speaker and language; use preview speed. A named speaker is shared across the supported languages of its own bank. |
| Indic Tiny | Choose the installed language-specific bank and its male/female preset; preview speed. Presets from different banks are not presented as the same person. |
| Pocket-TTS | Choose a stock voice or a local clone; advanced controls expose generation and buffering options. A clone uses the English Pocket model, not a translation or a new multilingual model. |
| Phonon English | Use the optional offline encoder to create a voice, import a compatible file, or browse 37 presets. No speed slider. |
| Phonon Multilingual ONNX | Choose a speaker for the text language. Five ready starter voices; browse the [102-voice catalog](phonon-voices-index.md) for others. Downloads are optional; installed voices run locally. |
| Reverb | Choose among its language-specific presets or record or import a WAV and confirm its exact transcript to clone locally. CPU render time can be long; a voice preview is a useful check before reading a chapter. |

Change one setting at a time and preview the same sentence. Extra CPU threads can increase heat or battery use; do not assume that the largest setting is fastest.
