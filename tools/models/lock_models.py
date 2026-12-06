#!/usr/bin/env python3
"""Regenerate the experimental HF artifact lock from reviewed immutable revisions.

Run explicitly when reviewing an upstream update. This never tracks `main` and
never downloads large weights. fetch_models.py consumes the resulting lock offline.
"""
import hashlib
import json
from pathlib import Path
from urllib.request import urlopen

PINS = {
    "matcha_litert": ("litert-community/Matcha-TTS", "143eb4236e8c81ea6849ede31f7f088ea2393cfa"),
    "inflect_litert": ("litert-community/Inflect-Nano-v2", "5c184d02d4d1a7aacfa1e54f791f1e495cf52124"),
    "kokoro_litert": ("litert-community/Kokoro-82M", "5c76448fb5ba1c1ab1908ee881dbbaae634542af"),
    "qwen3_litert": ("litert-community/Qwen3-TTS-12Hz-0.6B-Base", "528cca7d2ddf6f5c1e1127f24a7f8786f80fa6e8"),
    "vibevoice_litert": ("mlboydaisuke/VibeVoice-Realtime-0.5B-LiteRT", "05c7f292daaf90e014255959aac5d452ba5ae07d"),
    "qwen3_arm_custom": ("Arm/qwen3-tts-0-6b-custom-voice-mix-precision", "193726246bc3df42f3a83c97280b1a4dcb6a9803"),
    "qwen3_arm_base": ("Arm/qwen3-tts-0-6b-base-mix-precision", "c62c16b5e7130db5a7ad2076e9fd87edd42f32ac"),
}
# Reference Qwen pipeline uses int4 talker + fp32 MTP/codec. Fast graphs must
# earn a separate parity profile; downloading alternatives does not enable them.
EXCLUDED = {
    # VITS flow layers are FP16-sensitive; baseline is the FP32 dynamic pair.
    "inflect_litert": {"inflect_decoder_fp16.tflite", "inflect_text_encoder_fp16.tflite", "inflect_decoder_static228.tflite", "bench.py", "bench_inputs.npz", "make_bench_inputs.py"},
    "kokoro_litert": {"kokoro_82m_fixedlen_fp32.tflite"},
    "qwen3_litert": {"talker_fp32.tflite", "mtp_folded_int8.tflite", "codec_partA.tflite", "codec_partB.tflite", "tokenizer.json"},
}


def main():
    models = {}
    for model_id, (repo, revision) in PINS.items():
        with urlopen(f"https://huggingface.co/api/models/{repo}/revision/{revision}?blobs=true", timeout=60) as response:
            metadata = json.load(response)
        assert metadata["sha"] == revision
        files = []
        for entry in sorted(metadata["siblings"], key=lambda item: item["rfilename"]):
            name = entry["rfilename"]
            if name.startswith((".", "samples/")) or name == "README.md" or name in EXCLUDED.get(model_id, set()):
                continue
            url = f"https://huggingface.co/{repo}/resolve/{revision}/{name}"
            size = entry["size"]
            digest = entry.get("lfs", {}).get("sha256")
            if digest is None:
                assert size < 5_000_000, f"Large non-LFS file requires review: {name}"
                with urlopen(url, timeout=60) as response:
                    content = response.read(size + 1)
                assert len(content) == size
                digest = hashlib.sha256(content).hexdigest()
            files.append(dict(path=name, url=url, size=size, sha256=digest))
        models[model_id] = dict(repository=repo, revision=revision, files=files)
    # The supplied VibeVoice HF repo omits its tokenizer. Pin the reference's
    # actual tokenizer separately; never silently use another Qwen tokenizer.
    revision = "6f90427ca2784b50ef9b9b7556aeecddd9748d70"
    for name in ("vocab.json", "merges.txt"):
        url = f"https://raw.githubusercontent.com/john-rocky/LiteRT-Models/{revision}/vibevoice/app/src/main/assets/{name}"
        with urlopen(url, timeout=60) as response:
            content = response.read(8_000_001)
        assert len(content) <= 8_000_000
        models["vibevoice_litert"]["files"].append(dict(path=name, url=url, size=len(content), sha256=hashlib.sha256(content).hexdigest()))
    destination = Path(__file__).with_name("models.lock.json")
    destination.write_text(json.dumps(dict(schema=1, models=models), indent=2) + "\n")
    print(f"Locked {len(models)} bundles in {destination}")


if __name__ == "__main__":
    main()
