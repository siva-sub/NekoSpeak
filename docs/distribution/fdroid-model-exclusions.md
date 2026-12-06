# Seven model findings: F-Droid packaging decision

The [1.5.9 source scan](../../distribution/fdroid/verification/1.5.9-source-scan.json) flagged one Misaki POS export and six Mithi Tiny archives. For the F-Droid candidate, exclude **both complete asset directories**, including their JSON sidecars. Do not rename, unpack into the APK, or fetch these files during the build. This decision is specific to the packaging variant; the upstream release has a different payload.

## English part-of-speech tagger

The [exporter](../../scripts/g2p/export_en_pos_model.py) reads tensors from an installed [en_core_web_sm 3.8.0](https://github.com/explosion/spacy-models/releases/tag/en_core_web_sm-3.8.0) model. With spaCy 3.8.16 it reproduced the 6,282,056-byte `en_pos_tagger.bin` exactly (SHA-256 `0f884fe5841b110c7457a3dd46c78236ad91dc6d028d4ebc37bb9f4c93c22bf3`); the JSON metadata also matched semantically. That reproduces the **conversion**, not training from free inputs. Explosion licenses the model under MIT; the release’s [source notices](https://huggingface.co/spacy/en_core_web_sm/blob/main/LICENSES_SOURCES) identify [OntoNotes 5](https://catalog.ldc.upenn.edu/LDC2013T19) as commercially licensed by Explosion. These are distinct claims; the model’s MIT license is not a grant to redistribute the corpus.

Omit `app/src/main/assets/misaki/pos/`. On a fresh install [PosTagger.create](../../g2p/src/main/kotlin/com/nekospeak/tts/engine/misaki/PosTagger.kt) returns null without these assets. [English G2P](../../g2p/src/main/kotlin/com/nekospeak/tts/engine/misaki/G2P.kt) keeps its heuristic tags. The [no-POS test](../../g2p/src/test/kotlin/com/nekospeak/tts/engine/misaki/EnWithoutPosTest.kt) exercises that path on 29 sentences using the US lexicons. It produces phonemes, not reference-quality POS disambiguation: in “Please record the record,” the heuristic stresses the first syllable both times. This is a pronunciation check, not a device synthesis test.

## Mithi Tiny

Omit `app/src/main/assets/mithi_tiny/`. Its six `.gz` files are unchanged copies of Oomni’s published inference files. The table gives SHA-256 of the **compressed** files; each equals the LFS object ID in the [pinned publisher inventory](https://huggingface.co/api/models/Oomni/mithi-tiny/tree/7015ece3e202cac76dfb12e1c73bf8225570666a?recursive=true).

| File | SHA-256 |
|---|---|
| `decoder.onnx.gz` | `79c4778baf7ba5fe7eb6e866302b7bd8ee40293e64d2816fa10ff107b3ae8d12` |
| `depth.bin.gz` | `1b0ed26b1077b841014246949f5aeae2b26cb72facf6a67f563585ca4e64b84b` |
| `reader.onnx.gz` | `bc7ecf52d343fb3a1fcc484c0124fd8de9cc4d49e44becf3c8d54c5b61680a17` |
| `word_encoder.onnx.gz` | `04ef0bb28cf4b7167e6df0d52285636ce296df4934de245b86c69bf3beb7cd64` |
| `writer_kv.onnx.gz` | `df96fd864b7fb721538f5caf4d01c783e6d8e67e0ac2f120b0fc4af496b86229` |
| `writer_mem.onnx.gz` | `2e69eb098a6de135f2351459189183961f55d9b2e7fc6994a32972561bfc9767` |

The [model card](https://huggingface.co/Oomni/mithi-tiny/blob/7015ece3e202cac76dfb12e1c73bf8225570666a/README.md) licenses the model under Apache-2.0 and names its upstream components. We verified artifact identity, not a build of those six inference files from pinned free sources. Mithi is not needed by the Paradee starter. Do not offer Satvik or Charvi as installed or fetch them on first run.

## Verification boundary

The recipe must remove both directories *before* the F-Droid source scan. Gradle’s F-Droid asset selection and the [APK contents check](../../scripts/fdroid/check-apk.py) are separate safeguards. A clean result for these paths does not clear the other model licenses or replace a buildserver run, an APK scan and an offline synthesis test of the resulting package.
