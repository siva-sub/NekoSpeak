"""Blindly transcribe handset captures; accepts a local multilingual faster-whisper checkpoint.
No reference text, prompt, audio upload, or English translation is used."""
import argparse
import json
from pathlib import Path
from faster_whisper import WhisperModel

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("checkpoint", type=Path)
parser.add_argument("audio_dir", type=Path)
args = parser.parse_args()
model = WhisperModel(str(args.checkpoint), device="cpu", compute_type="int8", cpu_threads=4, local_files_only=True)
for wav in sorted(args.audio_dir.glob("indic-*-*.wav")):
    lang = wav.stem.split("-")[1]
    # Whisper does not support Odia or Assamese language hints in every model.
    hint = lang if lang in model.supported_languages else None
    segments, info = model.transcribe(str(wav), language=hint, task="transcribe", beam_size=5, temperature=0, condition_on_previous_text=False)
    print(json.dumps({"file": wav.name, "hint": hint, "language": info.language, "seconds": round(info.duration, 2), "transcript": "".join(s.text for s in segments).strip()},ensure_ascii=False),flush=True)
