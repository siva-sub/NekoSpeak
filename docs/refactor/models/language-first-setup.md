# Reading-language setup and Android read aloud

## What the app does

Choose a reading language by its local name or its translated name. Setup lists matching speech models only, puts installed options first, and filters their speakers by actual Android voice locale. English Amy is bundled; Paradee is also bundled for its supported locales. Model and voice choices are saved together at Finish. Reopen the flow under Settings → Speech engine → Set up a reading language. Phonon and Reverb retain their noncommercial disclosures.

The final step offers Android text-to-speech settings and a separate optional screen-off reading help card. On OnePlus the latter opened the correct App info → Battery usage page, where the OEM offers Allow background activity, Smart mode, and Restrict background activity. No battery policy was changed. A battery exemption does not guarantee uninterrupted playback.

## Physical verification

OnePlus CPH2663, Android 16/API 36, ARM64. Isolated NekoSpeak QA app. The device UI stayed in English. Searched for Tamil, chose Mithi Tiny, downloaded the pack in the UI, selected Charvi, visited app-specific battery settings and returned, then finished setup. The original engine was not modified.

| System path | Selected language | Requested content | Engine voice | Result |
|---|---|---|---|---|
| OnePlus Text-to-speech settings → Language → Play sample | Tamil (India) | 81-character Settings sample | `mithi:ta:charvi` | `tts_speak_success`, 24 kHz |
| Same, with just the Android language changed | Hindi (India) | 51-character Settings sample | `mithi:hi:satvik` | `tts_speak_success`, 24 kHz |
| Android Accessibility Select to Speak, native `PROCESS_TEXT` handler | Tamil (India) | இன்று வானம் தெளிவாக இருக்கிறது. | `mithi:ta:charvi` | Reader displayed the text; `tts_speak_success` for 31 characters |
| Same handler | Hindi (India) | आज सुबह बच्चे स्कूल गए। | `mithi:hi:satvik` | Reader displayed the text; `tts_speak_success` for 23 characters |

Settings requests came from system UID 1000; selection requests came from the Accessibility reader UID. The events identify the exact QA engine, locale and utterance length. These tests establish routing and completed playback, not subjective pronunciation or uninterrupted overnight playback.

Long-pressing the Tamil paragraph in a separate native TextView test app and tapping Select all brought up Translate, Copy and Share, not Read aloud. The successful selected-text tests above launched the installed Accessibility Read aloud handler directly with the same text; they are not evidence that every app exposes that toolbar action. No personal document, clipboard or Chrome session was used.

The final QA build also played two Hindi paragraphs through stock `TextToSpeech.speak` with `supertonic_F1@hi`; both returned nonzero PCM and completed in order. The original English-style `supertonic_F1` remains valid. All three onboarding UI tests and both settings contract tests passed on this handset. The signed ARM64 app was updated side by side. Removed the disposable app and test package; the before/after secure TTS snapshots matched and `com.nekospeak.tts.dev` still had `supertonic` / `supertonic_F1`.

## Build validation

Managed `gradle_run.py run` results:

- “Are all starter voices compatible with their selected languages and does the setup UI compile?” `:data:testDebugUnitTest` initially failed: Italian Kokoro `if_sara` was being identified as `if`, not `it`. Corrected the locale/tag mappings.
- “Do corrected Kokoro locales, preserved Supertonic aliases and language-first setup pass tests and build?” Yes; `:data:testDebugUnitTest`, `:core:test`, QA APKs and release assembly passed.
- “Does the final language picker prefer offline models, show pinned sizes and compile with the real selection-menu fixture?” Data tests, QA builds and `:app:assembleRelease` passed. The first Kotlin standalone fixture lacked a runtime outside instrumentation and was replaced by a plain Android Java test fixture.
- “Do final unit tests and the signed release build pass alongside the standalone native selected-text host?” Yes; app, data and core tests and QA/release packaging passed.
- “Is the final native selection fixture discoverable and are the first-run UI tests independently runnable?” Final `:app:assembleDebugAndroidTest` passed; the fixture launched directly and all five UI/settings tests passed on the phone.

Finished the wrapper workflow, removing only its own logs. Signed release SHA-256: `191a31b802d28b59c4f1efd950acb36ff7d180802f924957e993c499c9b01d3c`.
