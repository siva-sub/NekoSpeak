# Physical Android reader validation — OnePlus CPH2663

## Scope
Android 16 / API 36, native ARM64 (SM7675), 4 KiB pages, about 15 GiB RAM. USB powered, battery 92%, battery saver off; thermal status initially light, later none. System locale `en-SG`, preferred engine `com.nekospeak.tts.dev`, saved model Supertonic F1. No AVD results are mixed into this report.

## Failure reproduced
In **Text-to-speech settings → Use system language**, **Play sample** was disabled on the installed development app. A stock `TextToSpeech(context, listener)` client bound to the preferred engine and reproduced `setLanguage(en_SG) == -2` before any app-specific extras or synthesis call. This is not the same as a successful named-engine `synthesizeToFile` test.

Android distinguishes voice callback results (`SUCCESS`/`ERROR`) from language-availability levels. The old service returned `LANG_COUNTRY_AVAILABLE` (1) for valid voice names instead of `SUCCESS` (0), so the framework rejected them. The sample activity also returned the generic Activity result rather than the TTS language result. See [Android TTS service](https://developer.android.com/reference/android/speech/tts/TextToSpeechService#onIsValidVoiceName(java.lang.String)) and [Settings sample handling](https://raw.githubusercontent.com/aosp-mirror/platform_packages_apps_settings/master/src/com/android/settings/tts/TextToSpeechSettings.java).

## Fix and coverage
- Stock voice loading and validation use the platform status codes and do not persist client selections. Language selection understands ISO2/ISO3 country codes and prefers the saved speaker within the requested locale. The sample activity resolves ISO3 language extras and returns a localized sample with the proper result code.
- Fixed preset lists can be enumerated without waiting for native model initialization. Regional English can use an English speaker without representing it as a distinct Singapore accent. Fixed-language models do not advertise unrelated languages in the Settings data response.
- A failed model replacement cannot masquerade as the requested model; explicit failed model requests do not emit unrelated Piper audio. Missing bank actions lead to Downloads, and cancelling the four-file Phonon import cleans up staging.
- Physical positive controls: signed 24 kHz Paradee and 16 kHz Amy WAVs, Paradee in four languages, Kitten 2 Mini production download and speech, Phonon 24 kHz and legal local import, Afrikaans multi-speaker Piper 22.05 kHz, UI onboarding, settings and Downloads. Assertions distinguish non-silent PCM and success from merely finding a service.

## Reader audio measurements
On the signed release with Paradee, one stock reader connection rendered the **same sentence** four times; times below are from submission to the first nonzero PCM buffer and to the completed WAV callback. They do not measure speaker/Bluetooth latency.

| Run | Rate | Audio duration | First nonzero PCM | WAV complete |
|---:|---:|---:|---:|---:|
| 1 | 1.0× | 3.750 s | 1,352 ms | 1,359 ms |
| 2 | 1.4× | 2.425 s | 161 ms | 168 ms |
| 3 | 1.4× | 2.425 s | 257 ms | 261 ms |
| 4 | 1.0× | 3.750 s | 281 ms | 294 ms |

Keep a single initialized `TextToSpeech` session per reading session; submit sentence/paragraph-sized work with `QUEUE_ADD`, reserve `QUEUE_FLUSH` for seeks or restarts, and call `shutdown()` when finished. The initial request was slower than the other three. This is a single-phone observation, not a general speed, power, or pitch benchmark.

The native preset matrix exercised ordinary `setLanguage`, `setVoice`, and two queued `speak` calls. Paradee (UK Isabella), Phonon, Kitten 2 (Danny), Kitten Nano, Kokoro and Pocket (Alba) each completed both utterances with nonzero PCM. Supertonic F1 originally completed both silently: its public JSON embeds `[1,50,256]` and `[1,8,16]` **nested** arrays rather than a flat float list. The fix handles both encodings, checks dimensions and caches the loaded speaker for later paragraphs.

F1 retest after the loader correction: the isolated native ARM64 build, using only the stock model files from the original installation, selected `supertonic_F1`, enumerated ten presets, and returned nonzero PCM for both queued sentences in order. First PCM was 5,569 ms, both playback completions 11,823 ms (single cold run, not a speed comparison).

The actual OEM Settings button was inspected on the original build and was disabled. Both Settings activities passed their result/locale assertions on the repaired QA build; the signed release accepted `en-SG` and produced non-silent queued playback with its bundled voice. This does not claim that a System Settings button tap, TalkBack gesture, acoustic recording or third-party reader UI was tested against the repaired package.

## Reproduction
Build the test client and app with `-PhandsetQa=true :app:assembleDebug :app:assembleDebugAndroidTest`. This changes only the debug application ID; the shipping release and default debug IDs are unchanged. Install the ARM64 app/test APKs side-by-side. `SystemReadAloudTest` uses `setLanguage`, `setVoice`, then two normal queued `speak` calls. Pass `-e readerEngine PACKAGE` to bind a named service; `-e useSystemDefault true` instead uses the default constructor and verifies the expected system preference. Use `SystemSpeechRateTest` for one fixed sentence at 1×, 1.4×, 1.4×, 1× on a single connection. `SettingsSpeechDataTest` validates the activities used by Settings; this alone is not evidence of an actual Settings button press.

## Device preservation
The installed development certificate does not match either available signing key. Do not uninstall to work around this: downloaded models and user recordings could be lost. The fixed release can be selected separately. No need to change locale, accessibility-service permissions, battery optimization, performance mode, or the system rate/pitch to make the fix work.

The later [Kitten intelligibility audit](kitten-2-quality.md) supersedes the earlier Nano PCM-only verdict. A 16 kHz fallback is not proof of Kitten speech. The signed release now has Nano 2/Eleanor ready in its own storage without modifying the original development installation.

Update: the [system reader and voice lifecycle report](system-reader-and-voices.md) supersedes the previous no-switch limitation: the OnePlus Settings **Play sample** was tested successfully on the signed release, then the original engine was restored.
