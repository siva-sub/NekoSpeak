# Can the Pocket encoder enroll a voice for multilingual Phonon offline?

> **Historical experiment, not a supported encoder.** Speaker likeness failed in actual use. For current Phonon options see the [voice library](../phonon-voice-library.md).

**Early, untrained experiment.** These results apply to the projections tested here. The later [trained adapter](phonon-trained-adapter.md) was also [withdrawn from Android](../phonon-on-phone.md).

Three ten-second synthetic recordings (Zoey, Easton and Juniper), no microphone or external service. Different reference and test text. Strict-loaded the actual licensed [`eustlb/pocket-tts-mimi`](https://huggingface.co/eustlb/pocket-tts-mimi) checkpoint in offline mode. Tested the real Phonon core/flow/decoder graphs. Nothing personal was recorded, downloaded or uploaded for this experiment.

Pocket encode returned `[1,125,32]`; direct prefill rejected it. Two shape-compatible candidates were serialized as F32 `speaker_wavs` files and read back: (1) Pocket’s own 32→512 `latent_proj`; (2) its 512-channel pre-downsample encoder state averaged over each 16-frame window. Both had valid Phonon `[1,512,125]` shape. Each was tried raw and with per-channel mean/std calibration computed from 95 other public voice presets, explicitly excluding the three reference speakers. No speaker identity was used to select a prior.

Requested sentence: **The green suitcase is waiting beside the window.** Offline Whisper returned the complete sentence for 3/3 official controls, 0/6 raw bridges and **6/6 calibrated bridges**. The raw bridges hit the 12-second safety cap instead of stopping normally. The calibrated outputs were 2.88–3.12 s. A no-reference average-preset control also produced nearly the same sentence, so intelligibility alone does not establish cloning.

Independent offline [WeSpeaker ResNet34](https://huggingface.co/Wespeaker/wespeaker-voxceleb-resnet34/tree/ff1ac5bca8ef11e90662b879aa923979e0bd277b) speaker verification: cosine similarity against three source clips; columns below list Zoey, Easton and Juniper in that order. This is a small synthetic identification check, not a biometric identity claim. The Pocket round trip is a codec-preservation control on the same content; official Phonon controls use the new sentence.

| Render | Correct source | Source cosine scores | Nearest reference |
|---|---:|---|---|
| control | 3/3 | 0.784, 0.861, 0.831 | zoey, easton, juniper |
| pocket-roundtrip | 3/3 | 0.902, 0.948, 0.921 | zoey, easton, juniper |
| projected | 1/3 | 0.095, 0.162, 0.035 | easton, easton, zoey |
| hidden | 1/3 | 0.102, 0.169, 0.182 | juniper, juniper, juniper |
| projected-cal | 1/3 | 0.268, 0.418, 0.258 | easton, easton, easton |
| hidden-cal | 1/3 | 0.169, 0.464, 0.232 | easton, easton, easton |

**Finding:** The encoder preserves the reference through its own codec, and calibration makes Phonon speak intelligibly. But both calibrated bridges collapse to the same nearest reference speaker regardless of the input. They are not reliable clones. A trained speaker-specific adapter would be a new experiment; these results do not rule out all offline approaches. Do not ship these bridges as enrollment.

Reproduce: run `tools/models/verify_phonon_assets.py`, then `tools/models/fetch_authorized_codec.py` to prepare the local assets. Run `tools/models/probe_pocket_phonon.py`, then `tools/models/calibrate_pocket_phonon.py` with `HF_HUB_OFFLINE=1`. Score with `tools/models/score_phonon_probe.py` after placing the [pinned verifier](https://huggingface.co/Wespeaker/wespeaker-voxceleb-resnet34/resolve/ff1ac5bca8ef11e90662b879aa923979e0bd277b/voxceleb_resnet34.onnx) in `.cache/phonon-multi-check/verifier.onnx` (SHA-256 `9fea6516d7ad6bf0a76c7689f5a49b65d330fad6dde96c91bb4435ffbfe056a1`). The experiment used CPU PyTorch 2.15.0, Transformers 5.24.1, ONNX Runtime 1.32.0, SciPy, SoundFile and Kaldi-native-fbank; transcription used local multilingual faster-whisper.
