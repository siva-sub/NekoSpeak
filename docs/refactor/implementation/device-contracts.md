# Device contract checks

Use a disposable Android test device. The verified emulator was API 36 with ARM64 translation; the ARM64 split runs the shipping native libraries. The universal APK intentionally retains the baseline ABI matrix (including the absence of JNI wrappers in the x86 slices). Do not treat adb exit status as JUnit success: require `OK (N tests)` and inspect skips. Do not clear application data or switch the system default.

## Standard smoke test

Build `:app:assembleDebug :app:assembleDebugAndroidTest`. Install the ARM64 debug split and the matching test APK. Explicitly name the device if others are attached.

```sh
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
adb -s emulator-5554 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5554 shell am instrument -w -e class com.nekospeak.tts.engine.FrameworkReaderTest,com.nekospeak.tts.engine.EndToEndSynthesisTest,com.nekospeak.tts.engine.LegacyRoutingDeviceTest,com.nekospeak.tts.ui.OnboardingFlowTest,com.nekospeak.tts.ui.ModelCardTest,com.nekospeak.tts.ui.DownloadsRouteTest,com.nekospeak.tts.ui.SettingsControlsTest,com.nekospeak.tts.ui.ShellNavigationTest com.nekospeak.tts.dev.test/androidx.test.runner.AndroidJUnitRunner
```

Also run `KokoroPronunciationTest`, `OpenJtalkLoadTest`, `EspeakInitializationTest` and `MemoryTest` in the engine package for the language/native gates. The pronunciation test distinguishes installed BART assets from mapped eSpeak. The Settings/first-run tests restore affected preferences, but this is not a test recipe for someone’s daily-use device.

## Minified framework reader

On an isolated emulator without a user-installed release, install the ARM64 **release** split as `com.nekospeak.tts`. Keep the debug instrumentation APK installed. Run the reader test with `-e readerEngine com.nekospeak.tts`. It calls Android’s actual `synthesizeToFile`, checks the terminal callback, RIFF header and non-silent PCM. The test host has narrow TTS engine discovery in its debug manifest. Confirm the release PID logs `Starting synthesis` / `Synthesis complete`; initialization alone can succeed after Android falls back to another engine.

## Pocket encoder and separate-process playback

Tests opt in only with fixtures. Keep all fixture files under the **debug cache** (`cache/pocket-clone-fixtures/`), not the active `files/pocket/` tree. Stage `mimi_encoder_int8.onnx` and an authorized reference WAV as `alba.wav`. For full playback also stage `flow_lm_main_int8.onnx`, `flow_lm_flow_int8.onnx`, `text_conditioner_int8.onnx`, `mimi_decoder_int8.onnx`, `tokenizer.model` and `bos_before_voice.npy`. See the pinned public [English bundle](https://huggingface.co/KevinAHM/pocket-tts-onnx/tree/58a6d00cf13d239b6748cb0769f35c580a8f606c/onnx/english_2026-04). Verify staged file hashes against the local artifacts. The clone tests make no network requests.

- Run `PocketCloneDeviceTest` with `-e pocketCloneFixtures staged` for private input handoff and encoder/persistence/deletion.
- Generate a fresh UUID. Pass it as `-e pocketRestartId <uuid>` to `com.nekospeak.tts.engine.PocketRestartTest#stageSelectedClone`. Require success. In a **second** instrumentation invocation with the same UUID run `com.nekospeak.tts.engine.PocketRestartTest#restartedEngineSpeaksThenDeletesSelectedClone`. The test checks different PIDs, stored ID, actual non-silent output and deletion of both `.bin`/`.emb`. Never point it at a user’s real model directory.
- Neither case grants microphone permission or records ambient speech. Physical mic quality and listening evaluation are separate, consent-dependent checks.
