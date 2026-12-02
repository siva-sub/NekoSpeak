# Building the F-Droid candidate

This is an unsigned ARM64 packaging experiment for [RFP #4923](https://gitlab.com/fdroid/rfp/-/work_items/4923), not store metadata ready to merge. Do not install it over the signed GitHub release. The [asset audit](../../docs/distribution/fdroid-asset-audit.md) lists unresolved licensing and scanner findings.

Use a fresh checkout of the packaging branch. The [CI workflow](../../.github/workflows/fdroid-build.yml) lists the exact tracked inputs to remove there, Android SDK/NDK/CMake versions, Rust target and build commands. `native-fetch.sh` is the networked source preparation step. The build scripts consume pinned sources and put their outputs under `build/fdroid/`; no private keys or models are fetched by these scripts. The initial Gradle and Cargo dependency setup needs network access. See the workflow for which directory is on `PATH` and which tasks run.

The [recipe draft](metadata/com.nekospeak.tts.yml) is deliberately disabled. Use `fdroid readmeta` and `fdroid lint com.nekospeak.tts` inside a current fdroiddata checkout. For inclusion, adapt the pinned source preparation to the buildserver, then require a clean `fdroid build`, APK scanner and offline TTS test with the disputed assets actually removed or cleared. A source scan is not a substitute for those gates.
