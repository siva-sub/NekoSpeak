# Android release upgrade check

## 1.5.9 — external reader binding

All three 1.5.9 APKs (code 26) matched the 1.5.8 release signing certificate and passed the 16 KiB ZIP alignment check. On a OnePlus CPH2663 running Android 16, the signed ARM64 APK installed over production 1.5.8 without uninstalling; the application UID and first-install timestamp stayed the same. ReadEra 26.12.04+2380 listed NekoSpeak under English. Selecting `af_heart` and playing a test passage produced 51,600 frames for a 26-character sentence from the production NekoSpeak service. Android Settings’ sample was not used as a substitute for this check.

**1.5.8 (25) over stable 1.5.7 (24):** All three production APKs passed signature verification with the same stable signer and package ID. The universal APK retains both ARM variants; ARMv7 was checked statically, not on a 32-bit phone. On the OnePlus ARM64 handset, the isolated QA app updated in place from 24 to 25 and launched. With synthetic markers, it removed both named retired encoder files and kept an adjacent file. Preset/import discovery, saved voice removal, and the unavailable-preview regression passed. This was a QA-package upgrade on hardware, not a production-package install.

The 1.5.5 ARM64 candidate (code 22, SHA-256 `0aac62b4061497b254992825e04cebb9ff08c62cbcba6606dabf92b334bdb17b`) has the stable package and signing certificate; the verifier accepted published stable 1.4.2 (16) → 1.5.5 (22). This check is static for this specific APK, not a new live upgrade test.

Do **not** uninstall to get around an “incompatible update”. Uninstalling clears app-private downloads, settings and cloned voices. An APK with the same application ID but a different signing certificate is not an update.

| Actual GitHub asset tested | Version code | SHA-256 signing certificate | Result updating to 1.5.2 (19) |
|---|---:|---|---|
| [Stable v1.4.2 universal](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.4.2) | 16 | `0f9e1865041815fa9a33b714a7281ce8c97eb1424686d7b446196b181d1f1c8a` | `adb install -r` succeeded; normal launch, no onboarding loop. |
| [Prerelease v1.5.0 universal](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.0) | 17 | `c0c604f84a4936c8cd641ff1749ce9f21b722fe9e88a26be09325dfe33a68c1b` | `INSTALL_FAILED_UPDATE_INCOMPATIBLE`; original 1.5.0 remained installed. ARM64 v1.5.0 also has this certificate. |

**Final signed candidate:** the same stable-derived installation then updated in place to **1.5.3 (20)**. Android retained its original UID, first-install time and sentinel hash and launched successfully. The ARM64 candidate SHA-256 is `10ca2cfc1cc128bb245bef12819c8462ac23b4a49110f39692ff6589b9235994`. The automated APK gate also compared version 20 directly with both published signer populations.

The tested universal APKs were downloaded with `gh release download`, not rebuilt from tags. Package: `com.nekospeak.tts`. Binary SHA-256: v1.4.2 `1b7b1d66bef7d558b5dc67ae85c5442ac5de78320e3b982aac3768961edd2346`; v1.5.0 `19443eb9724d1e439a9465fbb3d6359a7956562704c274916edc902762db38fe`. Tests used an isolated API 36 emulator. Only test data existed on it. The physical user installation was never downgraded or cleared.

The stable test chose Piper/Amy during old onboarding and changed CPU threads to 3. After replacement the UI retained Amy and CPU Threads: 3 and skipped onboarding; package appId 10218, original install timestamp, and SHA-256 of a seeded external app-files sentinel were unchanged. This is not exhaustive verification of every historical voice cache or a real user’s clone.

A second, fresh direct test replaced the actual v1.4.2 universal APK with the final signed ARM64 v1.5.3 APK (`adb install -r`): normal launch; appId `10220`, first-install timestamp and SHA-256 `5765ceae45bd45bbafc571595e84718294818bdeaa82ec09d645af373381ad02` of the seeded app-files sentinel were identical before and after.

**[1.5.7 release](https://github.com/siva-sub/NekoSpeak/releases/tag/v1.5.7) (version code 24):** The ARM64, ARMv7 and universal APKs all match stable 1.4.2 (16) by package and signer and have a higher version code. The ARM64 APK was also compared with local 1.5.6 (23). [Checksums for each installer](https://github.com/siva-sub/NekoSpeak/releases/download/v1.5.7/SHA256SUMS.txt). These were static checks, not a new live upgrade on ARMv7. The differently signed v1.5.0 prerelease is not an in-place upgrade path.

**Maintainer action for v1.5.0:** locate the original prerelease signing key or CI signing service. With the key, produce and test a separate same-signer update for that installed population; alternatively design a supported Android signing-lineage transition with both keys and compatible platform levels. Simply increasing the version code, re-signing the existing app with the stable key, or retagging a release will not work. Keep the stable updates signed by the stable key.
