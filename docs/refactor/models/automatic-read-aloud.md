# Automatic Read aloud

Android’s requested locale is a hint, not a description of the selected text. An English system voice can send a Tamil passage or a bilingual heading. Explicit in-app audition requests still honor the specified model and voice.

## Settings and defaults

Settings → Read aloud shows whether **this package** is Android’s preferred engine. The system settings button opens the Android picker; displaying status does not change it. Automatic matching and the basic offline fallback are on by default. Users can turn either off, remember one preferred voice per language, or forget that choice. Turning automatic matching off restores ordinary requested/saved-voice behavior. No manual override is enabled by default. The dedicated **Voices by language** picker is discoverable both from the main Voices screen and from Settings → Read aloud. It shows the automatic recommendation, then lets you select an installed model and speaker for that language only. Save explicitly enables the choice; Pause preserves it, Enable resumes it, and Reset returns to automatic. Neither editing this screen nor synthesis changes the main model or speaker.

## Contributing a model

1. Register the model as a speech engine in the model catalog. Provide truthful installed-file checks, voice IDs and locale metadata. A catalog entry alone must not imply an installed voice. Dynamic/on-demand banks should supply their local voice inventory; packaged voices do not require a download.
2. Provide a factory implementation of `TtsEngine` that returns its actual sample rate and honors cancellation. No change to the reader’s ranking loop is needed.
3. Test with an external Android client that requests **English**, supplies **no target voice or model extras**, and submits text in the new voice’s language. Check the rendered model/voice and transcribe its audio; a callback alone is not evidence of the correct language.

## Routing contract

- Split readable text at script changes, keeping marks, original UTF-16 offsets and Japanese Han/kana together. Shared-script clauses can also change language at punctuation or sufficiently well-evidenced word boundaries; short ambiguous switches are not guessed word by word. A run that uses a shared script goes through language identification. Short names and closely related languages may be ambiguous; this is not a machine translation service.
- For each run, try the remembered language voice, then compatible voices of the current bank, then other installed catalog/Piper voices. If enabled, use the packaged basic voice when no neural candidate can render. Never fetch a model during playback or intentionally substitute an English voice for a detected non-English run.
- **Keep the speaker consistent** is on by default. After an explicit per-language override, prefer the previous multilingual preset if supported, then catalog voice type within an eligible bank. Supertonic F1–F5/M1–M5 each keep their preset across 31 locales; Mithi shares named speakers within a bank. Different banks or merely matching gender are never advertised as the same speaker. **Match and compare voices** lets you audition a reference and candidate, filter all/same speaker/voice type, and accept the choice before saving.
- All spans of one request share one PCM callback lifecycle. Streaming resampling reconciles engines with different sample rates, and highlight offsets refer to the original selection. An error after audio delivery is terminal rather than replaying the start of the phrase.
- Keep the selected engine and at most one alternate resident; cancellation is forwarded to the rendering engine.

## Reproducing the mixed-heading regression

Use `Upcoming Events (நாட்காட்டி)` as one selection. Expect one Android utterance and two ordered nonempty rendered ranges: English 0–16, Tamil 16–28. Use the blind handset test with `blindLanguages=mixed`; `tools/models/verify_blind_reader.py` checks its instrumentation report against its service events. For broader runs omit the language list. The validator checks the actual rendered language as well as completion and PCM.
