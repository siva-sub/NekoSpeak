# NekoSpeak for F-Droid

The packaging branch builds an offline edition of NekoSpeak 1.5.9 (version code 26) for ARM64. It has the same application ID as the GitHub release (`com.nekospeak.tts`), but it is **not** a signed GitHub update. An APK signed by F-Droid cannot update a GitHub-signed installation in place. Do not uninstall a working installation just to try the candidate.

## What is in this edition?

The existing Android reader and settings use eight bundled Paradee voices for English (US and UK), French, Hindi and Spanish. There is no remote model catalog, voice recording, microphone permission, or internet permission. The release does not bundle Amy, Mithi, Phonon voice prompts, Pocket, ML Kit or Play AI Delivery. The non-F-Droid build retains its original catalog.

The application sources are MIT. The combined F-Droid build links eSpeak NG (GPL-3.0-or-later). Native libraries and pronunciation dictionaries are built from pinned speech sources. The [bundled Paradee graph](../../docs/distribution/fdroid-paradee-provenance.md) is the publisher’s unmodified Apache-2.0 export; **it is not retrained by this build**. See the [excluded models and pronunciation tradeoff](../../docs/distribution/fdroid-model-exclusions.md).

## Tested release candidate

[Machine-readable verification record](verification/1.5.9-deployment-verification.json)

Source: [`df0c54b7`](https://github.com/siva-sub/NekoSpeak/commit/df0c54b7d8907a69e621f4ab92979dd9282e1f74). In the pinned F-Droid GitLab CI image configuration, `fdroid readmeta`, metadata lint, the prepared source check, `fdroid build --on-server --scan-binary`, the payload postcheck, and the binary scanner passed. This was a local run of the CI environment, not a claim of a production F-Droid signing/buildserver run. The source scan recorded 908 explicit acoustic-data exceptions (explained below), zero errors. No APK scanner exception was used.

The unsigned output was `com.nekospeak.tts` 1.5.9 (26), ARM64 only, **51,190,548 bytes**, SHA-256 `efd308ee134dec574152566b355689b41f5e5fedf1834a8fb5b5c68d48f64904`. On an Android 16 emulator in airplane mode, a distinct reader UID selected `af_heart` and synthesized “A red kite.” to a 72,044-byte 16-bit WAV (peak sample magnitude 12,110) from a disposable test-signed copy. The original APK retained its hash. The final manifest had neither internet nor microphone permission. Four additional debug instrumentation cases covered inventory, absent clone/download controls, and service rejection of Amy.

## Reproduce the package

Use the [metadata recipe](metadata/com.nekospeak.tts.yml) and the three [source-library definitions](srclibs/) in a current `fdroiddata` checkout. Work in a clean checkout, not over existing downloads, signing keys or an Android project with local changes. For example, from the `fdroiddata` root:

```sh
cp "$NEKOSPEAK/distribution/fdroid/metadata/com.nekospeak.tts.yml" metadata/
cp "$NEKOSPEAK"/distribution/fdroid/srclibs/*.yml srclibs/
fdroid readmeta
fdroid lint com.nekospeak.tts
fdroid build --test --stop --scan-binary com.nekospeak.tts:26
```

Use F-Droid’s current build environment and Gradle driver: it checks the 9.9.3 distribution against the [Gradle transparency log](https://gitlab.com/fdroid/gradle-transparency-log). Do not use `--skip-scan` or force a failing build. Never distribute or install an unsigned build as a release.

## Source scanner exception proposed for review

An unrestricted scan of the [first offline candidate](verification/1.5.9-phsource-baseline.json) stopped on 908 binary-format **inputs** in eSpeak’s `phsource` directory. These are [editable phoneme spectra](https://github.com/espeak-ng/espeak-ng/blob/ac6ce80001843459bf2cf3e15ea3cc911f4d9555/docs/phontab.md#L52-L55), not prebuilt JNI libraries or downloaded Android code. [F-Droid’s own eSpeak recipe](https://gitlab.com/fdroid/fdroiddata/-/blob/a34d67201081231c89d8da9f02a5294f7f6e9201/metadata/com.reecedunn.espeak.yml#L55-66) excludes that data directory from its generic binary check. Our proposed exception is limited to `fdroid-input/espeak-ng/phsource/*/*`. Before scanning, the [validator](../../scripts/fdroid/native-check-phsource.py) checks every relative name, file type and byte in the pinned input tree (214 text sources, 203 WAVs, 411 SPECTSEQ and 497 SPECTSQ2 files); executable or changed content fails. No exception covers an Android dependency, trained voice graph, app source, generated library or APK. This is a reviewable metadata decision, not approval by F-Droid.

## Verification history

The [old source findings](verification/1.5.9-source-scan.json) and [old APK findings](verification/1.5.9-apk-scan.json) describe the **superseded** `ed02462` candidate, not the current edition. The inclusion request is [F-Droid RFP #4923](https://gitlab.com/fdroid/rfp/-/work_items/4923).
