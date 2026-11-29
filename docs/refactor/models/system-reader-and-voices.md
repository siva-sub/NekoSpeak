# OnePlus read-aloud, latency, and voice lifecycle

## System Settings
Physical OnePlus CPH2663, Android 16/API 36, ARM64, `en-SG`. With explicit permission we temporarily changed the preferred engine from `com.nekospeak.tts.dev` to the signed `com.nekospeak.tts`, fully reopened OEM Text-to-speech settings, and tapped **Play sample**. The previously greyed-out control became enabled. The signed service received the 93-character Settings sample, selected `kitten2:en:eleanor`, and started 24 kHz synthesis at 1×. An unqualified Android TextToSpeech constructor also used the signed engine, discovered ten voices, and returned nonzero PCM for both queued paragraphs. No microphone capture, Bluetooth, TalkBack or individual third-party reader UI is implied. Original engine restored, original rate 100, pitch and locale overrides unset.

## Stock Android reader timings before tuning
One run per engine, 4 requests of the same English sentence at 1×, one reader connection; independent QA processes on the same physical device. First request after binding is not a guaranteed cold filesystem or cold device. Bind includes setLanguage. TTFA is submission to first **nonzero PCM callback**, not audible sound. RTF is submission-to-file-completion / generated WAV duration; below 1 means faster than real time. Warm = median of subsequent three. These are observations, not universal performance or an intelligibility score. Pocket used only the Alba public fixture; its actual generated durations varied between 1.20–2.32 s.

| Engine | Bind+language / discovery ms | First TTFA ms | Warm TTFA ms | First RTF | Warm RTF |
|---|---:|---:|---:|---:|---:|
| paradee_v1.3_en | 52 / 0 | 3284 | 357 | 0.88 | 0.10 |
| piper_en_US-amy-low | 2055 / 1334 | 415 | 228 | 0.11 | 0.06 |
| kitten2_nano_en | 58 / 1 | 4619 | 1008 | 1.16 | 0.25 |
| kitten2_mini_en | 42 / 0 | 11666 | 8574 | 3.09 | 2.27 |
| supertonic | 66 / 1 | 5758 | 3796 | 1.48 | 0.97 |
| pocket_v1 | 2064 / 334 | 4443 | 2770 | 2.04 | 2.06 |
| kokoro_v1.0 | 1544 / 2 | 5273 | 3598 | 1.51 | 1.03 |

## CPU acceleration experiment
Identical local graph, Eleanor, 1×, same short sentence; thread order 1/2/4/4/2/1, three requests per session, discard the first for warm comparisons. Native inference test, not framework playback. Outputs retained the same number of samples within each model at every thread setting.

nano: 1 thread(s) 1380 ms / RTF 0.35; 2 thread(s) 885 ms / RTF 0.22; 4 thread(s) 607.5 ms / RTF 0.15.
mini: 1 thread(s) 8563 ms / RTF 2.27; 2 thread(s) 4919 ms / RTF 1.30; 4 thread(s) 2760.5 ms / RTF 0.73.

The shipping Kitten runtime was fixed at one intra-op CPU thread. Use the configured CPU count bounded to 1–4 and available processors. Do not force six or eight threads into all graphs. Reuse a single reader connection and use sentence/paragraph-sized requests: both Kitten graphs emit their first PCM only after the chunk finishes. No warm-up utterance is generated behind the user’s back.

## Dependency and provider decision
Current stable checks: [LiteRT 2.4.1](https://github.com/google-ai-edge/LiteRT/releases/tag/v2.4.1), [AGP 9.5.3](https://developer.android.com/reference/tools/gradle-api), [Kotlin 2.4.21](https://kotlinlang.org/docs/releases.html), [Gradle 9.9.3](https://services.gradle.org/versions/current), coroutines 1.11.0 and JTransforms 3.2. Kept [ONNX Runtime Android](https://central.sonatype.com/artifact/com.microsoft.onnxruntime/onnxruntime-android/versions) at 1.27.0 despite 1.32.0 being available: newer versions previously crashed in the project’s translated-emulator environment. That is not evidence of a native ARM handset crash. Keep the current toolchain; its Gradle/AGP pair is newer than the Kotlin fully tested matrix.
ORT uses CPU EP, ALL_OPT and intra-op thread counts; no XNNPACK/NNAPI/QNN provider is registered. LiteRT is CPU-only. No blanket GPU/NPU/fast-math or thread-spinning change: graph partitions, 32-bit fallbacks, acoustic parity, sustained battery/thermals and other hardware would need testing. No 16 KiB page compatibility claim.

## After tuning: independent Android reader retest
| Model | Bind+language / discovery ms | First TTFA ms | Median warm TTFA ms | First / warm RTF |
|---|---:|---:|---:|---:|
| piper_en_US-amy-low | 46 / 1 | 3510 | 266 | 0.93 / 0.07 |
| kitten2_nano_en | 64 / 0 | 4044 | 641 | 1.02 / 0.16 |
| kitten2_mini_en | 61 / 1 | 5958 | 3036 | 1.58 / 0.81 |
| pocket_v1 | 66 / 2 | 3226 | 2391 | 3.11 / 2.00 |

Piper now enumerates in 1 ms instead of 1,334 ms; Pocket in 2 ms instead of 334 ms with one installed preset. This moves initialization off discovery: Piper’s first request includes work previously hidden in bind/discovery; its warm rendering stayed fast. These are not hardware-cold or sustained thermal benchmarks. Mini now renders faster than real time when warm, but its first chunk still costs seconds. Keep Paradee as the bundled ARM64 starter; use bundled Amy for light devices. Nano is the more responsive optional Kitten voice. Pocket is the cloning option, **not** a recommended real-time reader on this handset and not certified for speaker likeness.

## Clone and voice lifecycle
Only Pocket supports real voice cloning. Private QA input: three previously generated Eleanor sentences, concatenated into one 9.30 s, 24 kHz mono WAV (446,444 bytes). No microphone capture, private voice recording, cloud upload, or original-app clone was used. Fresh encoder initialization: **142 ms**; feature extraction, encode and persistent save: **1,151 ms**; state size **442,455 bytes**. These are one observed sample and do not include recording or file-picker time. In a separate process, discovery took **16 ms**; switching away/back restored the clone, the Android reader generated a non-silent 24 kHz WAV, and deletion removed it from the inventory and reverted selection to Alba. No biometric or subjective likeness claim.

Model switching now remembers the last compatible voice per model, including distinct selections for the two Kitten banks; first use or missing/removed compatible voices use the model default. Android discovery for Pocket includes present references and disk-backed clones immediately; missing Kitten/Phonon data is not reported as an installed preset. The UI offers Pocket installation before cloning, confirms permanent deletion, reports elapsed time after encoding, and does not silently select a newly created voice. The latest saved settings from external reader clients do not overwrite the user’s app preference.

The UI uses an explicit Pocket-only management action, switches it to an installation link when Pocket is unavailable, and distinguishes “shown” from “ready” voices. Imported WAVs must have a bounded valid PCM/float format; the encoder consumes at most 30 seconds. Always record/import only material you have permission to use.

Phonon (separately authorized private ARM64 import, not included in the APK) also passed the same four requests: 61 ms bind+language, 0 ms discovery, 524 ms first TTFA, **107 ms median warm TTFA**, 0.34 first / **0.21 warm RTF**, 3.28 s of audio per request. This model streamed PCM before WAV completion.

## Final signed build end-to-end evidence
Release SHA-256 `70624871902258eedf025d26a1cd0eaa9923e506602cbe8b8470d6849864fd32`. The physical Settings app (UID 1000) recorded **`tts_speak_success`** for the 93-character OEM sample, signed engine, rate/pitch 100. Android logged engine latency **1,676 ms**, engine total **7,284 ms**, audio latency **1,695 ms**. Unlike the WAV TTFA benchmark this includes OS audio routing; it is not a microphone measurement. The stock default-reader check immediately afterward received first nonzero PCM at 516 ms and completed two queued utterances in 4,312 ms. The earlier release’s Settings sample logged 2,640 ms audio latency on a different run; those are single observations, not a controlled speedup.

Playback and engine/language discovery passed on the physical device. System speech rate affects duration on the tested rate-capable model (see the earlier [rate experiment](physical-reader-validation.md)); Phonon uses native speed. The OS pitch field appeared in telemetry, but the current synthesis path does not implement a pitch-shift control: it is **not** a validated audible setting. Third-party accessibility app behavior, Bluetooth delay, long-form battery use and speaker similarity were not measured.

On-device UI regression: the first clone-action test timed out even though the installed Pocket bank and synthetic clone were present. Moving the action to the top app bar made it accessible and testable: the real screen opened the clone options, Cancel kept the selected voice and its file; Delete removed it and restored Alba. Missing draft/invalid WAV feedback, Settings voice data and localization, selected-voice persistence, and the signed reader also passed.

Final accelerated signed Nano/Eleanor and QA Mini/Eleanor: blind offline ASR again matched all 25/25 reference words for each bank across three handset WAVs. Core (10), engines (118), data (15), and service (6) JVM tests reported zero failures/errors. The disposable QA packages and their cloned voices were removed; the signed release and original development app remain installed.
