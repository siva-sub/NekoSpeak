"""Generate an English test vector with the real Misaki G2P and pinned Paradee graph."""
import argparse
import hashlib
import json
from pathlib import Path

import numpy as np
import onnxruntime as ort
from misaki.en import G2P


def verified(path, digest):
    if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        raise ValueError(f'wrong asset: {path}')
    return path


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('directory', type=Path)
    p.add_argument('language', choices=['en-us', 'en-gb'])
    p.add_argument('texts', nargs='+')
    args = p.parse_args()
    cfg = json.loads(verified(args.directory / 'config.json', '021428dbdf35d2cc1d25f66e012ca2fef0439326eb3d60bea79955e223fdd713').read_text())
    graph = verified(args.directory / 'onnx/paradee_int8.onnx', 'f68ed87562d040693dd0dd34e99c11b35ca24294e2149b840503bd1f25a2199f')
    g2p = G2P(british=args.language == 'en-gb', trf=False, fallback=None)
    voice = 'af_heart' if args.language == 'en-us' else 'bf_isabella'
    idx = cfg['voices'].index(voice)
    ort.set_seed(42)
    options = ort.SessionOptions()
    options.intra_op_num_threads = 1
    model = ort.InferenceSession(str(graph), options, providers=['CPUExecutionProvider'])
    rows = []
    for text in args.texts:
        phones = g2p(text)[0]
        ids = [0, *(cfg['vocab'][ch] for ch in phones), 0]
        pcm, = model.run(['waveform'], {'input_ids': np.array([ids], np.int64), 'voice': np.array([idx], np.int64), 'speed': np.array([1], np.float32)})
        assert pcm.shape[0] == 1 and pcm.size and np.isfinite(pcm).all() and np.mean(pcm.astype(float)**2) >= 1e-10
        rows.append(dict(text=text, language=args.language, voice=voice, voice_index=idx, phonemes=phones, samples=pcm.size, input_ids=ids))
    print(json.dumps(rows, ensure_ascii=False, indent=2))
