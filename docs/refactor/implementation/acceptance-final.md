# Integration acceptance

## Conditions

Local dirty checkout on `fix/all-github-issues` (base `7da75c4`); no commit, push, system default change or asset cleanup. Debug application and installed minified release have different IDs. Functional tests use an API 36 x86_64 emulator with ARM64 translation; no physical hardware, microphone capture, listening or acceleration-performance claim.

## Refactor-checkpoint release fingerprints (SHA-256)

These identify the earlier refactor build, not binaries rebuilt after the [extended Misaki audit](misaki-corpus-and-efficiency.md).

| APK | SHA-256 |
|---|---|
| ARM64 | `e0d8805bcbc2564c9d944895085fb31d7f252e0d1f6062f103314911d205defd` |
| ARMv7 | `704049cbc10dfc02e93fbfa2c818b1d59e65a90ddee9968025d1bd121cfe4b9e` |
| Universal | `7cbfe3f9014c6f3aa5ff517c8c6ff16f6823b0643bb0edeac4de066c79b9b0cc` |

## Evidence

- Current integrated host suite: **278 tests; 0 failures, errors or skips**. Includes a real localhost HTTP response deliberately cut short on attempt 1; attempt 2 must request bytes starting at the saved offset, produce exact bytes and never expose a partial installed file. The actual live catalog Kokoro model and voice pack also downloaded on the disposable emulator.
- Six registered engine families use an injectable `OnnxSessions` interface. The artifact layout is shared between model installation and inference; existing paths and preference keys stay intact. Piper graphs with identical path/revision/options are reference-counted to avoid both closing a live reader’s graph and allocating one whole native graph per simultaneous reader. The Android lease test closes one owner and executes the other.
- ARM64, ARMv7 and universal release splits built; OpenJTalk JNI export present on ARM64 and OpenJTalk absent on ARMv7 as originally required. New AndroidX brought a Room/WorkManager release-only reflection failure: assembly/debug did not catch it. Preserving only the generated database implementation’s constructor fixed startup; **1/1** named release `synthesizeToFile` test passed, including non-silent RIFF/WAVE PCM.
- **74/74** debug methods passed across nine isolated shards (2+1+1+5+6+1+1+18+39), including real Kokoro previews, ready-engine session reuse, JNI, memory callbacks, 17 legacy routing vectors, settings, downloads, onboarding and clone failure handling.
- Final reader override regression: with Kitten saved, an explicit Kokoro request produced non-silent 24 kHz WAV while preserving both saved model and voice. The same-voice Piper reader produced 16 kHz on the signed release. The last test pass also rechecked rejected-request recovery and all 69 independent Misaki phone cases.
- Launcher fallback packages and themed cutout rendering passed Android checks. Final independent recommendations and runtime version exclusions are in [the dependency audit](dependencies-and-acceleration.md).
- Extended device gates are run with heavyweight integrations isolated by process. A single instrumentation process that accumulated models while the host was also shrinking a release timed out and was terminated by Android (`LOW_MEMORY`); this is not a passing result. The real cold Pocket gate subsequently passed **2/2** with the other TTS package stopped and no concurrent build: a 10-second reference was encoded; a new process read the persisted selection, synthesized and deleted it. This is not a claim about a physical microphone or subjective voice fidelity.
