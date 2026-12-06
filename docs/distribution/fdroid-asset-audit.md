# F-Droid packaging review

The [packaging request](https://gitlab.com/fdroid/rfp/-/work_items/4923) is open. This branch is for testing; it is not an F-Droid release or an update to the GitHub APK.

**Historical review:** The findings below describe the earlier multi-engine packaging experiment. For the Paradee-only candidate, see the [current build and verification guide](../../distribution/fdroid/README.md), [model exclusions](fdroid-model-exclusions.md) and [Paradee provenance](fdroid-paradee-provenance.md).

## Native and language runtime

On ARM64 the release uses five external native files. eSpeak NG, Open JTalk, Phonon’s Rust runtime and JNI bridge, and Reverb’s renderer can now be rebuilt from source. Pocket uses ONNX Runtime, **not** a checked-in `libptts_ffi.so`. The Android JNI wrappers also linked against those five fresh outputs locally. The F-Droid configuration uses Android’s script/platform language detection without Google ML Kit.

## Data that still needs a packaging decision

| Data | Evidence and action |
|---|---|
| Piper Amy Low (bundled) | Its [model card](https://github.com/siva-sub/NekoSpeak/blob/v1.5.8/app/src/main/assets/licenses/piper-amy/MODEL_CARD.md) says it descends from Ryan; [Piper’s licensing guidance](https://github.com/OHF-Voice/piper1-gpl/blob/main/docs/COMMERCIAL_USE.md) identifies Ryan descendants and undocumented Amy recordings. Do not redistribute in F-Droid without rights evidence. Removing just the model file is not enough: onboarding and Android voice discovery currently assume Amy exists. |
| Paradee and Mithi Tiny (bundled) | [Paradee](https://huggingface.co/sahilmahendrakar/Paradee-8M-v1.3) and [Mithi Tiny](https://huggingface.co/Oomni/mithi-tiny) publish Apache-2.0 licenses. Preserve their notices and document source revisions and conversion provenance for scanner review. A model file is not a native library. |
| Optional downloads | [Phonon English](https://github.com/siva-sub/NekoSpeak/blob/v1.5.8/app/src/main/assets/licenses/phonon/ATTRIBUTION.txt) and [Reverb](https://github.com/siva-sub/NekoSpeak/blob/v1.5.8/app/src/main/assets/licenses/reverb/NOTICE.txt) have noncommercial terms. [Supertonic](https://github.com/siva-sub/NekoSpeak/blob/v1.5.8/app/src/main/assets/licenses/supertonic-3/NOTICE.txt) has use restrictions. Review consent, availability and the [Non-Free Assets anti-feature](https://f-droid.org/en/docs/Anti-Features/#NonFreeAssets). A request-only download is not the same as a bundled asset. |
| Other inputs | The [celebrity prompt collection](https://huggingface.co/datasets/sdialog/voices-celebrities) needs clear rights or exclusion. The [English POS export](../../scripts/g2p/export_en_pos_model.py) reads weights from spaCy’s en_core_web_sm. Using spaCy 3.8.16 and en_core_web_sm 3.8.0, the existing exporter regenerated all 6,282,056 bytes of the POS file identically; its metadata also matched. Preserve upstream notices. Also trace the denoising graph and third-party pronunciation code. MIT is the upstream application-code license, not a blanket license for every asset or linked component. |

## Verification boundary

Using fdroidserver 2.4.6 on a clean export of `40aabfd`, with the shipped JNI directory, optional ML Kit source directory and Gradle wrapper JAR removed, the **source** scanner reported 132 findings: 121 eSpeak data files, two Japanese dictionary files, six Mithi gzip assets, the Misaki tagger, one Android test fixture, and an unrelated JavaScript manifest. No scanner exception was used. This result does not cover the final APK, external source trees or model licenses. At `36cf641` we regenerated eSpeak using its upstream sources and the complete Japanese dictionary using the [Debian-published 1.11 source](https://deb.debian.org/debian/pool/main/o/open-jtalk/open-jtalk_1.11-5.dsc). All four Japanese binaries matched the GitHub release by SHA-256. The eSpeak output contained every filename in the release and synthesized a non-silent English sample on the host.

After removing those precompiled assets plus the non-runtime JavaScript manifest and test-only archive, a second clean-export source scan reported **seven** findings: the Misaki POS file and six Mithi model archives. All six Mithi gzip files decompress to the catalogued sizes; the **compressed archives** match the SHA-256 LFS object IDs at the [pinned publisher revision](https://huggingface.co/Oomni/mithi-tiny/tree/7015ece3e202cac76dfb12e1c73bf8225570666a/onnx). No `scanignore` or `scandelete` was used. This does not establish that every other asset is free or that the APK passes a binary scan. An inclusion MR still needs a passing build in the F-Droid environment, rights to the shipped assets and an honest starter voice.
