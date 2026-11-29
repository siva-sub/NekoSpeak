"""Offline byte check for the official Inflect-Mini-v3 run.py speech package."""
import argparse
import hashlib
import json
from pathlib import Path
import sys

REVISION = 'fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6'
MANIFEST = 'release-manifest.json'
MANIFEST_SHA256 = '3ea59af9e4d64d9f9cfd07085ab73cbcf70e74875440539f36abd09bdb8834a5'


def digest(path):
    h = hashlib.sha256()
    with path.open('rb') as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(chunk)
    return h.hexdigest()


def verify(root, expected_manifest):
    raw = (root / MANIFEST).read_bytes()
    if hashlib.sha256(raw).hexdigest() != expected_manifest:
        raise ValueError(f'{MANIFEST}: not the pinned manifest')
    files = json.loads(raw)['files']
    for name, spec in files.items():
        path = root / name
        if not path.is_file():
            raise ValueError(f'{name}: missing or not a file')
        if path.stat().st_size != spec['bytes'] or digest(path) != spec['sha256']:
            raise ValueError(f'{name}: size or SHA-256 mismatch')
    return len(files)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path, help='extracted official release directory')
    args = parser.parse_args()
    try:
        count = verify(args.directory, MANIFEST_SHA256)
    except (OSError, ValueError) as exc:
        sys.exit(str(exc))
    print(f'{REVISION}: {count} package files match; runtime, rights and synthesis NOT verified')
