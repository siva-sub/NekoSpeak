"""Transcribe captured 24-kHz handset files locally with pinned per-language IndicConformer. No prompt/reference."""
import argparse, itertools, json, wave
from pathlib import Path
import numpy as np
import sherpa_onnx
from scipy.signal import resample_poly

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("model_dir", type=Path)
parser.add_argument("audio_dir", type=Path)
args = parser.parse_args()
paths = sorted(args.audio_dir.glob("indic-*-*.wav"))
for lang, files in itertools.groupby(paths, key=lambda f: f.stem.split("-")[1]):
    if lang == "en": continue  # English uses a different vocabulary.
    rec = sherpa_onnx.OfflineRecognizer.from_nemo_ctc(model=str(args.model_dir/lang/"model.int8.onnx"), tokens=str(args.model_dir/"tokens.txt"), num_threads=4, decoding_method="greedy_search")
    for file in files:
        with wave.open(str(file)) as wav:
            assert (wav.getframerate(),wav.getnchannels(),wav.getsampwidth()) == (24000,1,2)
            samples = np.frombuffer(wav.readframes(wav.getnframes()), dtype="<i2").astype(np.float32) / 32768
        stream = rec.create_stream(); stream.accept_waveform(16000,resample_poly(samples,2,3).astype(np.float32))
        rec.decode_stream(stream)
        print(json.dumps({"file":file.name,"seconds":round(len(samples)/24000,2),"transcript":stream.result.text.strip()},ensure_ascii=False), flush=True)
