#!/usr/bin/env python3
"""Offline CPU reference for four fixed Paradee 1.3 test utterances, not a general TTS CLI."""
import argparse
import hashlib
from importlib.resources import files
import json
from pathlib import Path
import re
import sys
import wave

REVISION = 'b569f5efb789af5ba643a44af348427242ceb784'
CASES = Path(__file__).resolve().parents[2] / 'app/src/androidTest/assets/engine_vectors/paradee/cases.json'


def checked_asset(directory, name, digest):
    path = directory / name
    if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        raise ValueError(f'wrong SHA-256 for {path} (expected revision {REVISION})')
    return path


def frontend(text, language):
    if not isinstance(text, str) or not text.strip():
        raise ValueError('empty text')
    if language == 'fr-fr':
        from misaki.espeak import EspeakG2P
        return EspeakG2P(language=language)(text)[0]
    dialect = {'en-us': 'us', 'en-gb': 'gb'}[language]
    if not re.fullmatch(r'[A-Za-z]+\.', text):
        raise ValueError('English fixture requires a single dictionary word and a period')
    lexicon = files('misaki').joinpath('data', dialect + '_gold.json')
    pronunciation = json.loads(lexicon.read_text(encoding='utf-8'))[text[:-1].lower()]
    if not isinstance(pronunciation, str):
        raise ValueError('ambiguous dictionary entry is outside the fixture scope')
    return pronunciation + '.'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--model-dir', required=True, type=Path)
    parser.add_argument('--cases', default=CASES, type=Path)
    parser.add_argument('--wav-dir', type=Path, help='optional directory for mono PCM16 output')
    args = parser.parse_args()
    config = json.loads(checked_asset(args.model_dir, 'config.json', '021428dbdf35d2cc1d25f66e012ca2fef0439326eb3d60bea79955e223fdd713').read_text())
    graph = checked_asset(args.model_dir, 'onnx/paradee_int8.onnx', 'f68ed87562d040693dd0dd34e99c11b35ca24294e2149b840503bd1f25a2199f')
    import numpy as np
    import onnxruntime as ort
    ort.set_seed(42)
    options = ort.SessionOptions()
    options.intra_op_num_threads = 1
    session = ort.InferenceSession(str(graph), options, providers=['CPUExecutionProvider'])
    cases = json.loads(args.cases.read_text(encoding='utf-8'))
    if not isinstance(cases, list) or not cases:
        raise ValueError('nonempty case list required')
    for i, case in enumerate(cases, 1):
        text, lang, voice = (case[k] for k in ('text', 'language', 'voice'))
        if config['languages'].get(voice) != lang or voice not in config['voices']:
            raise ValueError(f'case {i}: unknown voice or wrong language')
        index = config['voices'].index(voice)
        phones = frontend(text, lang)
        ids = [0, *(config['vocab'][p] for p in phones), 0]
        if not 3 <= len(ids) <= 512 or 0 in ids[1:-1]:
            raise ValueError(f'case {i}: invalid padded sequence')
        if (phones, ids, index) != (case['phonemes'], case['input_ids'], case['voice_index']):
            raise ValueError(f'case {i}: frontend mismatch: {(phones, ids, index)}')
        pcm, = session.run(['waveform'], {'input_ids': np.array([ids], dtype=np.int64), 'voice': np.array([index], dtype=np.int64), 'speed': np.array([1], dtype=np.float32)})
        if pcm.dtype != np.float32 or pcm.ndim != 2 or pcm.shape[0] != 1 or not pcm.size or not np.isfinite(pcm).all():
            raise ValueError(f'case {i}: invalid mono waveform')
        if pcm.size != case['samples']:
            raise ValueError(f'case {i}: unexpected sample count {pcm.size}')
        rms = float(np.sqrt(np.mean(pcm.astype(np.float64)**2)))
        if rms < 1e-5:
            raise ValueError(f'case {i}: silent waveform')
        if args.wav_dir:
            args.wav_dir.mkdir(parents=True, exist_ok=True)
            with wave.open(str(args.wav_dir / f'case-{i}.wav'), 'wb') as wav:
                wav.setparams((1, 2, config['sample_rate'], 0, 'NONE', 'not compressed'))
                wav.writeframes((np.clip(pcm, -1, 1) * 32767).round().astype('<i2').tobytes())
        print(json.dumps(dict(text=text, language=lang, voice_index=index, input_ids=ids, length=len(ids), sample_rate=config['sample_rate'], samples=pcm.size, rms=rms), ensure_ascii=False))


if __name__ == '__main__':
    try:
        main()
    except (OSError, ValueError, KeyError, TypeError, ImportError) as exc:
        sys.exit(f'Paradee check failed: {exc}')
