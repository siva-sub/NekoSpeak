#!/usr/bin/env python3
"""Blind local ASR: do not pass reference text, prompts, or voice labels to the recognizer."""
import argparse
import json
import wave
import numpy as np
from scipy.signal import resample_poly
from pathlib import Path
from faster_whisper import WhisperModel

parser = argparse.ArgumentParser()
parser.add_argument("model_dir", type=Path)
parser.add_argument("audio_dir", type=Path)
args = parser.parse_args()
asr = WhisperModel(str(args.model_dir), device="cpu", compute_type="int8", cpu_threads=4, local_files_only=True)
for path in sorted(args.audio_dir.rglob("sample-*.wav")):
    with wave.open(str(path)) as wav:
        assert wav.getframerate() == 24000 and wav.getnchannels() == 1 and wav.getsampwidth() == 2
        seconds = wav.getnframes() / wav.getframerate()
        pcm = np.frombuffer(wav.readframes(wav.getnframes()), dtype="<i2").astype(np.float32) / 32768
    audio16k = resample_poly(pcm, 2, 3).astype(np.float32)
    segments, _ = asr.transcribe(audio16k, language="en", beam_size=5, temperature=0, condition_on_previous_text=False)
    print(json.dumps({"sample": str(path.relative_to(args.audio_dir)), "seconds": seconds,
                      "transcript": " ".join(s.text.strip() for s in segments)}), flush=True)
