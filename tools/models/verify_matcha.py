#!/usr/bin/env python3
"""Independent host CPU reference for MatchaDeviceTest's fixed seeded sentence.

Adapted from john-rocky/LiteRT-Models@6f90427, matcha/scripts/kotlin_replica.py
(Apache-2.0), with the dictionary/algorithm from google-ai-edge/litert-samples@
bf92263. Uses the pinned graphs via Python Interpreter, not app production code.
Java's standard Random supplies the exact Android seed stream, unlike NumPy RNG.
This is one parity fixture, not a claim about every text or GPU correctness.

Requires ai-edge-litert==2.2.0, numpy and a JDK. See README.md.
"""
import argparse
import gzip
import json
import math
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory
import wave

import numpy as np
from ai_edge_litert.interpreter import Interpreter

TEXT = "Hello world. This is a speech test."


def graph(directory, filename):
    model = Interpreter(model_path=str(directory / filename), num_threads=4)
    model.allocate_tensors()

    def invoke(*inputs):
        details = model.get_input_details()
        assert len(inputs) == len(details)
        for info, value in zip(details, inputs):
            model.set_tensor(info["index"], np.asarray(value, dtype=info["dtype"]).reshape(info["shape"]))
        model.invoke()
        return [model.get_tensor(info["index"]) for info in model.get_output_details()]

    return invoke


def java_noise(count, seed):
    # The oracle must not use NumPy's different RNG or an unverified PRNG port.
    source = """import java.io.*; import java.util.Random;
class Noise { public static void main(String[] args) throws Exception {
 Random random = new Random(Long.parseLong(args[0]));
 DataOutputStream out = new DataOutputStream(System.out);
 for (int i=0; i<Integer.parseInt(args[1]); i++) out.writeFloat((float)random.nextGaussian());
 out.flush();
}}"""
    with TemporaryDirectory() as root:
        path = Path(root) / "Noise.java"
        path.write_text(source)
        result = subprocess.check_output(["java", str(path), str(seed), str(count)])
    return np.frombuffer(result, dtype=">f4").astype(np.float32)


def reference(directory):
    config = json.loads((directory / "config.json").read_text())
    symbols = {value: i for i, value in enumerate(config["symbols"])}
    with gzip.open(directory / "g2p_dict.txt.gz", "rt", encoding="utf-8") as stream:
        dictionary = dict(line.rstrip("\n").split("\t", 1) for line in stream if "\t" in line)
    ipa = ""
    for token in re.findall(r"[A-Za-z']+|[.,!?;:]", TEXT):
        ipa += (" " if ipa else "") + dictionary[token.lower()] if token[0].isalpha() else token
    ids = [symbols[phone] for phone in ipa]
    assert len(ids) <= 127
    padded = np.zeros(256, np.int32)
    padded[1:2 * len(ids):2] = ids
    mask = np.zeros((1, 1, 256), np.float32)
    mask[0, 0, :2 * len(ids) + 1] = 1
    embedding = np.fromfile(directory / "emb.bin", dtype="<f4").reshape(178, 192)
    encode = graph(directory, "matcha_textenc_fp16.tflite")
    mu, logw = encode(embedding[padded], mask)
    durations = np.ceil(np.exp(logw) * mask) * np.float32(.95)
    cumulative = np.cumsum(durations.reshape(-1), dtype=np.float32)
    length = int(cumulative[-1])
    assert 1 <= length <= 512, "Reference fixture must not truncate"
    mean = np.zeros((1, 80, 512), np.float32)
    for frame in range(length):
        phone = int(np.searchsorted(cumulative, frame, side="right"))
        mean[0, :, frame] = mu[0, :, phone]
    mel_mask = np.zeros((1, 1, 512), np.float32)
    mel_mask[0, 0, :length] = 1
    x = np.zeros_like(mean)
    x[0, :, :length] = java_noise(80 * length, 42).reshape(80, length)
    decode = graph(directory, "matcha_decoder_fp16.tflite")
    time = np.float32(0)
    dt = np.float32(.1)
    for _ in range(10):
        angles = np.array([np.float32(1000) * time * np.float32(math.exp(-i * math.log(10000) / 79)) for i in range(80)])
        time_embedding = np.concatenate((np.sin(angles), np.cos(angles)))
        velocity, = decode(x, mean, time_embedding, mel_mask)
        x += dt * velocity
        time += dt
    mel = np.zeros_like(x)
    mel[0, :, :length] = x[0, :, :length] * np.float32(2.116101) - np.float32(5.536622)
    vocode = graph(directory, "matcha_vocoder_fp16.tflite")
    pcm = np.clip(vocode(mel)[0].reshape(-1)[:length * 256], -1, 1)
    assert np.isfinite(pcm).all()
    return pcm, {"text": TEXT, "ipa": ipa, "phonemes": len(ids), "frames": length, "samples": len(pcm), "sample_rate": 22050}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", type=Path, default=Path(".cache/model-integration/weights/matcha_litert"))
    parser.add_argument("--output", type=Path, default=Path(".cache/model-integration/evidence/matcha-reference.wav"))
    parser.add_argument("--device-wav", type=Path)
    args = parser.parse_args()
    pcm, metrics = reference(args.directory)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(args.output), "wb") as out:
        out.setnchannels(1)
        out.setsampwidth(2)
        out.setframerate(22050)
        out.writeframes((pcm * 32767).astype("<i2").tobytes())
    metrics["rms"] = float(np.sqrt(np.mean(pcm.astype(np.float64) ** 2)))
    if args.device_wav:
        with wave.open(str(args.device_wav), "rb") as stream:
            assert (stream.getnchannels(), stream.getsampwidth(), stream.getframerate()) == (1, 2, 22050)
            device = np.frombuffer(stream.readframes(stream.getnframes()), dtype="<i2").astype(np.float64) / 32767
        assert device.shape == pcm.shape, f"Sample count mismatch: device={len(device)}, host={len(pcm)}"
        correlation = float(np.corrcoef(device, pcm)[0, 1])
        relative_rmse = float(np.sqrt(np.mean((device - pcm) ** 2)) / metrics["rms"])
        metrics.update(correlation=correlation, relative_rmse=relative_rmse)
        print(json.dumps(metrics, indent=2))
        assert correlation > .999 and relative_rmse < .01, "Device/host parity gate failed"
    else:
        print(json.dumps(metrics, indent=2))
    args.output.with_suffix(".json").write_text(json.dumps(metrics, indent=2) + "\n")


if __name__ == "__main__":
    main()
