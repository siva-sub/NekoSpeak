#!/usr/bin/env python3
"""Offline nano-edge CPU reference. Run in the read-only sandbox documented in README."""
import argparse
import json
from pathlib import Path
import runpy
import sys
import wave

import numpy as np
import onnxruntime as ort
from safetensors.numpy import load_file

HERE = Path(__file__).resolve().parent


def summary(key, x):
    a = np.asarray(x)
    if a.size == 0 or not np.isfinite(a).all():
        raise ValueError(f'{key}: shape={a.shape}, finite={np.isfinite(a).sum()}/{a.size}')
    return {'shape': list(a.shape), 'probe': a.ravel()[np.linspace(0, a.size - 1, 8, dtype=int)].tolist(),
            'rms': float(np.sqrt(np.mean(a.astype(np.float64) ** 2)))}


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('model_dir', type=Path)
    ap.add_argument('--wav-dir', type=Path)
    ap.add_argument('--diagnose', choices=('noise','jitter','both'), help='change only the named decoder input(s); never counts as a fixed-case pass')
    ap.add_argument('--capture', type=Path, help='write a NEW host baseline instead of comparing')
    args = ap.parse_args()
    d = args.model_dir.resolve()
    verifier = runpy.run_path(str(HERE.parent / 'verify_nanoedge.py'))
    verifier['check'](d, verifier['VECTORS'])  # includes the exact source blob of nano_frontend.py
    cases = json.loads((verifier['VECTORS'] / 'cases.json').read_text())
    fe = runpy.run_path(str(d / 'nano_frontend.py'))
    cfg = json.loads((d / 'config.json').read_text())
    voices = load_file(d / 'voices.safetensors')
    so = ort.SessionOptions(); so.intra_op_num_threads = 1
    encoder, frames, decoder = [ort.InferenceSession(str(d / 'onnx' / (n + '.onnx')), so, providers=['CPUExecutionProvider'])
                                for n in ('text_encoder', 'text_frames', 'decoder')]
    measured = []
    for case in cases['cases']:
        voice, text = case['voice'], case['text']
        frontend = fe['Frontend'](voice[0], str(d / 'frontend'))
        chunk, = frontend(text)  # locked short utterances are each a single chunk
        ids, tags = fe['model_input'](chunk, cfg['vocab'], cfg['tags'])
        pack = voices[voice]; row = min(len(ids) - 3, len(pack) - 1)
        style = pack[row][None].astype(np.float32)
        h, feat, dur = encoder.run(None, {'ids': np.array([ids], np.int64), 'tags': np.array([tags], np.int64),
                                         'style': style, 'speed': np.array([cases['speed']], np.float32)})
        count = int(dur.sum())
        asr, f0, energy = frames.run(None, dict(hidden=h, feat=feat, dur=dur, style=style, frames=np.zeros(count, np.float32)))
        shape = (1, f0.shape[1] * 300)
        noise, jitter = [np.full(shape, cases['decoder_inputs'][k], np.float32) for k in ('noise', 'jitter')]
        if args.diagnose in ('noise','both'):
            noise = np.random.default_rng(0).standard_normal(shape).astype(np.float32)
        if args.diagnose in ('jitter','both'):
            spectrum = np.fft.rfft(np.random.default_rng(1).standard_normal(shape[1]))
            spectrum[int(25 * shape[1] / 24000) + 1:] = 0
            jitter = np.fft.irfft(spectrum, shape[1]).astype(np.float32)[None]
        y, = decoder.run(None, dict(asr=asr, f0=f0, energy=energy, style=style, noise=noise, jitter=jitter))
        if y.dtype != np.float32 or y.ndim != 2 or y.shape[0] != 1:
            raise ValueError(f'unexpected waveform {y.shape} {y.dtype}')
        tensors = {k: summary(k, x) for k, x in zip(('style','hidden','feat','asr','f0','energy'), (style,h,feat,asr,f0,energy))}
        finite = int(np.isfinite(y).sum())
        valid = bool(y.size and finite == y.size)
        if valid:
            tensors['waveform'] = summary('waveform', y)
            valid = tensors['waveform']['rms'] > 1e-5
        record = dict(text=text, voice=voice, phones=chunk.phonemes, ids=ids, tags=tags, style_row=row,
                      dur=dur.tolist(), frames=count, decoder_noise_shape=list(shape), sample_rate=24000, waveform_shape=list(y.shape), waveform_finite=finite, waveform_valid=valid, tensors=tensors)
        print(f"{voice}: ids={len(ids)} frames={count} finite_samples={finite}/{y.size} valid={valid} rms={tensors.get('waveform',{}).get('rms')}")
        measured.append(record)
        if args.wav_dir and valid:
            args.wav_dir.mkdir(exist_ok=True, parents=True)
            with wave.open(str(args.wav_dir / (voice + '.wav')), 'wb') as w:
                w.setparams((1, 2, 24000, 0, 'NONE', 'not compressed'))
                w.writeframes((np.clip(y,-1,1)*32767).astype('<i2').tobytes())
    failure = not all(r['waveform_valid'] for r in measured)
    if args.capture or args.diagnose in ('noise','both'):
        if args.capture:
            with args.capture.open('x') as f:
                json.dump(measured, f, indent=2, ensure_ascii=False); f.write('\n')
        if failure:
            raise ValueError('decoder produced invalid audio; no passing synthesis')
        return
    expected = json.loads((HERE / ('expected-jitter.json' if args.diagnose == 'jitter' else 'expected.json')).read_text())
    for got, want in zip(measured, expected, strict=True):
        ts, refs = got.pop('tensors'), want.pop('tensors')
        if got != want or ts.keys() != refs.keys():
            raise ValueError('discrete frontend or frame values differ')
        for key, tensor in ts.items():
            ref = refs[key]
            if tensor['shape'] != ref['shape']:
                raise ValueError(f'{key}: shape differs')
            np.testing.assert_allclose([*tensor['probe'],tensor['rms']], [*ref['probe'],ref['rms']], rtol=1e-4, atol=1e-5, err_msg=key)
    if failure:
        raise ValueError('Two fixed traces matched; decoder produced invalid audio. No passing synthesis.')
    print('Two real CPU references matched.')


if __name__ == '__main__':
    try:
        main()
    except (OSError, ValueError, AssertionError) as exc:
        sys.exit(str(exc))
