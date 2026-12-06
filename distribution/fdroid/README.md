# Building the F-Droid candidate

## Version 1.5.9 (26)

The [draft metadata](metadata/com.nekospeak.tts.yml) pins `ed02462a4e79600f6077e825d40294d50ce7afcf`, the merge of the upstream `v1.5.9` tag into the ARM64 packaging branch. Use that commit, not the tag alone: the release tag does not contain the F-Droid build switch. The release on GitHub and the unsigned F-Droid candidate are not interchangeable.

This is an unsigned ARM64 packaging experiment for [RFP #4923](https://gitlab.com/fdroid/rfp/-/work_items/4923), not store metadata ready to merge. Do not install it over the signed GitHub release. The [asset audit](../../docs/distribution/fdroid-asset-audit.md) lists unresolved licensing and scanner findings.

Use a fresh checkout of the packaging branch. The [CI workflow](../../.github/workflows/fdroid-build.yml) lists the exact tracked inputs to remove there, Android SDK/NDK/CMake versions, Rust target and build commands. `native-fetch.sh` is the networked source preparation step. The build scripts consume pinned sources and put their outputs under `build/fdroid/`; no private keys or models are fetched by these scripts. The initial Gradle and Cargo dependency setup needs network access. See the workflow for which directory is on `PATH` and which tasks run.

The [recipe draft](metadata/com.nekospeak.tts.yml) is deliberately disabled. Use `fdroid readmeta` and `fdroid lint com.nekospeak.tts` inside a current fdroiddata checkout. For inclusion, adapt the pinned source preparation to the buildserver, then require a clean `fdroid build`, APK scanner and offline TTS test with the disputed assets actually removed or cleared. A source scan is not a substitute for those gates.

### Checks on the pinned source

- `fdroid readmeta` and `fdroid lint com.nekospeak.tts` passed with fdroidserver 2.4.6.
- `fdroid scanner --force --json --exit-code com.nekospeak.tts:26` reported **seven errors, zero warnings**: the Misaki POS export and six Mithi archives. [Full scanner JSON](verification/1.5.9-source-scan.json). The scanner’s `--force` here selects the disabled entry; no findings were ignored or deleted. For this source scan, read the JSON: the CLI returned zero despite the seven errors.
- The local F-Droid host build resolved the NDK after using its full revision (`28.2.13676358`, r28c). The official fdroidserver 2.4.6 Gradle driver then refused the requested Gradle distribution at `clean`: `No hash for gradle version 9.9.3! Exiting...`. We did not skip its checksum or supply an unverified wrapper. This result concerns that driver version; check the current buildserver toolchain before submission.
- A private metadata copy enabled only this build for `fdroid build --server --test --stop --no-refresh --scan-binary com.nekospeak.tts:26`. The CLI selected version 26 but stopped before launching a VM: Vagrant was unavailable. No buildserver result is claimed. On a stock checkout the recipe also needs a source-preparation step for its pinned Git inputs, dictionary archive and locked Rust dependencies; a maintainer’s populated cache is not a substitute.

### What ran outside the F-Droid buildserver

The [clean CI ARM64 build](https://github.com/siva-sub/NekoSpeak/actions/runs/47627664950) and [Android contracts](https://github.com/siva-sub/NekoSpeak/actions/runs/47627665043) passed on the same source commit. Separately, an isolated local checkout removed the six paths in the recipe, rebuilt the native libraries and dictionaries using pinned source inputs, and produced an unsigned ARM64 `com.nekospeak.tts` APK, version 1.5.9 (26). The native/dictionary payload check passed. Its SHA-256 was `9e50c062e8d6ae37984d6c48fba25b8499f83afb985f903879023cedc83228d7`.

`fdroid scanner -v -e app-release-unsigned.apk` **failed (exit 1)**: 11 DEX signatures matched Google Play Core/asset delivery and Google Mobile Services. [Full list of matches](verification/1.5.9-apk-scan.json). The release runtime dependency graph traces `litert:2.4.1` → `litert-api:2.4.1` → `com.google.android.play:ai-delivery:0.1.1-alpha01` → Asset Delivery and Play Services even though the F-Droid configuration omits ML Kit. Investigate the delivery dependency and test the affected local models; do not suppress the scanner matches.

For a separate offline smoke test, we signed a copy with a disposable test key and installed it on an Android 16 emulator with Wi-Fi and mobile data disabled and airplane mode on. A different-UID reader selected `af_heart` and synthesized “A red kite.” to a 72,044-byte WAV (one instrumentation test passed). This is evidence of offline file synthesis with the current bundled assets, not clearance for distributing those assets or proof of audible quality. The scanned APK remained unsigned.

Keep the recipe disabled. Resolve the seven source findings, replace or remove non-free runtime dependencies, resolve voice redistribution (especially bundled Amy), stage the build inputs on a supported F-Droid toolchain, then repeat both scans and the offline test on the resulting APK.
