# NekoSpeak for F-Droid

The offline edition of NekoSpeak 1.5.9 (26) is ARM64-only. Its application ID and release signing certificate match the general GitHub APK; its bundled voices and permissions differ.

The [upstream-signed offline APK](https://github.com/siva-sub/NekoSpeak/releases/download/v1.5.9/NekoSpeak-1.5.9-fdroid-arm64.apk) is available on GitHub. [F-Droid inclusion](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/60902) is still under review; publishing the reference APK on GitHub is not publication in F-Droid.

## What is in this edition?

The existing Android reader and settings use eight bundled Paradee voices for English (US and UK), French, Hindi and Spanish. There is no remote model catalog, voice recording, microphone permission, or internet permission. The release does not bundle Amy, Mithi, Phonon voice prompts, Pocket, ML Kit or Play AI Delivery. The non-F-Droid build retains its original catalog.

The application sources are MIT. The combined F-Droid build links eSpeak NG (GPL-3.0-or-later). Native libraries and pronunciation dictionaries are built from pinned speech sources. The [bundled Paradee graph](../../docs/distribution/fdroid-paradee-provenance.md) is the publisher’s unmodified Apache-2.0 export; **it is not retrained by this build**. See the [excluded models and pronunciation tradeoff](../../docs/distribution/fdroid-model-exclusions.md).

## Current verified candidate

[App source `fedab0d8`](https://github.com/siva-sub/NekoSpeak/commit/fedab0d850e98d001c10649fa0de50f22642164a) · [GitHub build](https://github.com/siva-sub/NekoSpeak/actions/runs/47638536498) · [GitLab F-Droid job](https://gitlab.com/sivasub987/fdroiddata/-/jobs/18691571436) · [verification record](verification/1.5.9-submodule-reproducibility.json).

Three independently built, unsigned APKs (upstream GitHub Actions, GitLab F-Droid CI and a local run of the F-Droid CI image) matched **byte for byte**: 51,192,592 bytes, SHA-256 `eafd6da2e4591d17e3861e7f846d2cfc332735b3e5f098736980b5d8ba8c6451`. The [MR pipeline](https://gitlab.com/sivasub987/fdroiddata/-/pipelines/3160271634) passed all nine jobs; its reports contained only informational entries. The standalone APK scan exited 0. An independent reader on Android 16 in airplane mode produced a 72,044-byte WAV (PCM peak 12,285) using `af_heart` from a test-signed copy.

The [signed reference](https://github.com/siva-sub/NekoSpeak/releases/download/v1.5.9/NekoSpeak-1.5.9-fdroid-arm64.apk) is 51,285,167 bytes; SHA-256 `3da4c8ff4d94f6b4176df6bc2d8f8351322b03d455d738cd0eadfbc0ed457c46`. The published v2/v3 signature verified on an [independently built GitLab APK](https://gitlab.com/sivasub987/fdroiddata/-/jobs/18692070273) using F-Droid’s verifier. The [signed-reference pipeline](https://gitlab.com/sivasub987/fdroiddata/-/pipelines/3172672908) passed all nine jobs and reported a reproducible build. Its binary, the public reference and the signed reconstruction were byte-identical ([signed verification record](verification/1.5.9-upstream-signature.json)).

## Previous verified recipe (before submodule migration)

[Machine-readable verification record](verification/1.5.9-deployment-verification.json)

Source: [`df0c54b7`](https://github.com/siva-sub/NekoSpeak/commit/df0c54b7d8907a69e621f4ab92979dd9282e1f74). In the pinned F-Droid GitLab CI image configuration, `fdroid readmeta`, metadata lint, the prepared source check, `fdroid build --on-server --scan-binary`, the payload postcheck, and the binary scanner passed. This was a local run of the CI environment, not a claim of a production F-Droid signing/buildserver run. The source scan recorded 908 explicit acoustic-data exceptions (explained below), zero errors. No APK scanner exception was used.

The unsigned output was `com.nekospeak.tts` 1.5.9 (26), ARM64 only, **51,190,548 bytes**, SHA-256 `efd308ee134dec574152566b355689b41f5e5fedf1834a8fb5b5c68d48f64904`. On an Android 16 emulator in airplane mode, a distinct reader UID selected `af_heart` and synthesized “A red kite.” to a 72,044-byte 16-bit WAV (peak sample magnitude 12,110) from a disposable test-signed copy. The original APK retained its hash. The final manifest had neither internet nor microphone permission. Four additional debug instrumentation cases covered inventory, absent clone/download controls, and service rejection of Amy.

## How F-Droid discovers updates

The F-Droid update bot follows stable edition tags named `fdroid-vMAJOR.MINOR.PATCH`, beginning with [`fdroid-v1.5.9`](https://github.com/siva-sub/NekoSpeak/tree/fdroid-v1.5.9). The ordinary `v*` tags are different builds and do not match. For the next release, bump the Android `versionCode` and `versionName`, verify the offline edition, then tag and push that exact source commit using the same naming scheme. Never move an existing release tag. F-Droid reads the version from the app and generates a new recipe pinned to the matching commit; its normal build, verification and signing rules still apply.

Tested with the real `fdroid checkupdates --auto`: the submitted 1.5.9 recipe was unchanged, and a disposable 1.5.8 (25) metadata baseline generated 1.5.9 (26) pinned to `fedab0d850e98d001c10649fa0de50f22642164a`. No simulated version or recipe was published.

## Reproduce the package

Copy the [metadata recipe](metadata/com.nekospeak.tts.yml) into a current `fdroiddata` checkout. The recipe checks out the upstream Git submodules at the commits recorded in the application source; no separate `srclibs` definitions are needed. Work in a clean checkout, not over existing downloads, signing keys or an Android project with local changes. From the `fdroiddata` root:

```sh
cp "$NEKOSPEAK/distribution/fdroid/metadata/com.nekospeak.tts.yml" metadata/
fdroid readmeta
fdroid lint com.nekospeak.tts
fdroid build --test --stop --scan-binary com.nekospeak.tts:26
```

Use F-Droid’s current build environment and Gradle driver: it checks the 9.9.3 distribution against the [Gradle transparency log](https://gitlab.com/fdroid/gradle-transparency-log). Do not use `--skip-scan` or force a failing build. Never distribute or install an unsigned build as a release.

## Why equal source did not initially produce equal APKs

Successful builds and scans alone did not establish reproducibility. Comparing the GitHub, GitLab and local archives isolated three causes:

- The MeCab host compiler read two dictionary CSVs in filesystem order. Sorting their filenames makes the dictionary identical even when their creation order is reversed.
- R8 narrowed the coroutine continuation type in one build but not another. The F-Droid-only rules preserve both the private `emitAbort` helper and its public synthetic forwarding method. The differing baseline profile contained the corresponding DEX checksum. Global minification remains enabled.
- The linker derived JNI build IDs before Android stripped debug information. Normalizing source, build and NDK paths fixes those IDs without dropping debug information or disabling build IDs.

## Using the upstream release signature

A repeatable unsigned APK is only the first step. For F-Droid to publish an upstream-signed build, it must verify the signature against its own build. The [general v1.5.9 APKs](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.9) contain different code and voices and cannot serve as the reference. Do not pin a GitLab CI test certificate or sign a downloaded MR artifact.

For each new offline release:

1. Build this edition in an upstream-controlled checkout of the exact commit using the submitted recipe. Compare the untouched unsigned output with a separate F-Droid build; investigate any differences before signing.
2. Sign a **copy** of that reviewed upstream output with the established NekoSpeak release key through the existing secure release process, using Build Tools 37.0.0 `apksigner sign --alignment-preserved true`. Keep the key and passwords out of the repository and issue tracker. Verify the signed copy using `apksigner verify --verbose --print-certs`. The SHA-256 fingerprint on the public v1.5.9 ARM64 release is `0f9e1865041815fa9a33b714a7281ce8c97eb1424686d7b446196b181d1f1c8a`.
3. Publish the signed F-Droid edition as a **distinct asset**, without overwriting the general APKs. Pin the verified certificate using `AllowedAPKSigningKeys` and the exact asset URL using the versioned `Binaries` URL in downstream metadata. Verify that the public signed APK matches an independent unsigned build with `apksigcopier compare --unsigned signed-reference.apk independently-built-unsigned.apk`, then rerun downstream CI. The recipe must never fall back to the general-release APK or a different certificate.

See [F-Droid’s signing and verification policy](https://f-droid.org/docs/Reproducible_Builds/).

## Source scanner exception proposed for review

An unrestricted scan of the [first offline candidate](verification/1.5.9-phsource-baseline.json) stopped on 908 binary-format **inputs** in eSpeak’s `phsource` directory. These are [editable phoneme spectra](https://github.com/espeak-ng/espeak-ng/blob/ac6ce80001843459bf2cf3e15ea3cc911f4d9555/docs/phontab.md#L52-L55), not prebuilt JNI libraries or downloaded Android code. [F-Droid’s own eSpeak recipe](https://gitlab.com/fdroid/fdroiddata/-/blob/a34d67201081231c89d8da9f02a5294f7f6e9201/metadata/com.reecedunn.espeak.yml#L55-66) excludes that data directory from its generic binary check. Our proposed exception is limited to `fdroid-input/espeak-ng/phsource/*/*`. During `init`, before scanning, the [validator](../../scripts/fdroid/native-check-phsource.py) checks every relative name, file type and byte in the pinned input tree (214 text sources, 203 WAVs, 411 SPECTSEQ and 497 SPECTSQ2 files); executable or changed content fails. No exception covers an Android dependency, trained voice graph, app source, generated library or APK. This is a reviewable metadata decision, not approval by F-Droid.

## Verification history

The [old source findings](verification/1.5.9-source-scan.json) and [old APK findings](verification/1.5.9-apk-scan.json) describe the **superseded** `ed02462` candidate, not the current edition. The inclusion request is [F-Droid RFP #4923](https://gitlab.com/fdroid/rfp/-/work_items/4923).
