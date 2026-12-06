"""Offline asset check; never imports the model's Python or runs inference."""
import argparse
import hashlib
import json
import sys
from pathlib import Path

REVISION = '05a5440992f07bf80ebf74943141ee84c8939ed0'
VECTORS = Path(__file__).resolve().parents[2] / 'app/src/androidTest/assets/engine_vectors/nanoedge'
LOCKS = {'assets.json': 'b1c47420b7e24085897f3daa3818134a57c81348ec55cfec1d82944a68a1cbfb',
         'cases.json': 'f721f283f81f44b5a39cb4daf1d71387733d6cca2c3aa81b9e557063a092526b'}


def check(model_dir, vectors):
    data = {}
    for name, expected in LOCKS.items():
        raw = (vectors / name).read_bytes()
        if hashlib.sha256(raw).hexdigest() != expected:
            raise ValueError(f'changed test fixture: {name}')
        data[name] = json.loads(raw)
    print(f"revision={REVISION} cases={len(data['cases.json']['cases'])} inputs=verified")
    print('NOT MEASURED: frontend ids/tags/style row; text_encoder hidden/feat/dur; '
          'text_frames sum(dur)/asr/f0/energy; decoder 24000 Hz waveform')
    if model_dir is None:
        print('asset check skipped (vectors only)')
        return
    errors = []
    for name, expected in data['assets.json'].items():
        path = model_dir / name
        if not path.is_file():
            errors.append(f'missing: {name}')
            continue
        with path.open('rb') as f:
            # Git stores ordinary files as framed SHA-1 blobs; LFS records raw SHA-256.
            digest = (hashlib.sha1(f'blob {path.stat().st_size}\0'.encode())
                      if len(expected) == 40 else hashlib.sha256())
            for block in iter(lambda: f.read(1024 * 1024), b''):
                digest.update(block)
        if digest.hexdigest() != expected:
            errors.append(f'wrong digest: {name}')
    if errors:
        raise ValueError('\n'.join(errors))
    print(f"assets matched={len(data['assets.json'])}; inference not run")


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    mode = p.add_mutually_exclusive_group(required=True)
    mode.add_argument('--model-dir', type=Path)
    mode.add_argument('--vectors-only', action='store_true')
    p.add_argument('--vectors', type=Path, default=VECTORS)
    args = p.parse_args()
    try:
        check(args.model_dir, args.vectors)
    except (ValueError, OSError) as e:
        sys.exit(str(e))
