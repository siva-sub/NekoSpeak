"""Read-only inventory for a pinned Android Reverb program and external codec source assets."""
import argparse
import hashlib
import json
from pathlib import Path
import sys

MANIFEST = Path(__file__).resolve().parents[2] / 'app/src/androidTest/assets/engine_vectors/reverb/fingerprints.json'
TARGETS = {'vulkan': 'model/executorch/vulkan/int4/reverb_vulkan_int4.pte', **{
    f'qnn-v{arch}': f'model/executorch/qnn/int4/reverb_qnn_int4_v{arch}.pte'
    for arch in (69, 73, 75, 79, 81)}}
COMMON = ('model/tokenizer.json', 'model/tokenizer_config.json', 'voices/en_female_narrator.json',
          'codec/config.json', 'codec/preprocessor_config.json', 'codec/model.safetensors')


def check(directory, backend, fingerprints):
    problems = []
    for name in (TARGETS[backend], *COMMON):
        path = directory / name
        spec = fingerprints[name]
        if not path.is_file():
            problems.append(f'missing: {name}')
            continue
        if path.stat().st_size != spec['size']:
            problems.append(f'wrong size: {name}')
            continue
        if 'sha256' in spec:
            digest, expected = hashlib.sha256(), spec['sha256']
        else:
            digest = hashlib.sha1(f"blob {spec['size']}\0".encode())
            expected = spec['git_blob_sha1']
        with path.open('rb') as stream:
            for part in iter(lambda: stream.read(1024 * 1024), b''):
                digest.update(part)
        if digest.hexdigest() != expected:
            problems.append(f'wrong digest: {name}')
    return problems


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('backend', choices=TARGETS)
    parser.add_argument('directory', type=Path)
    args = parser.parse_args()
    try:
        errors = check(args.directory, args.backend, json.loads(MANIFEST.read_text()))
    except OSError as exc:
        sys.exit(str(exc))
    if errors:
        sys.exit('\n'.join(errors))
    print('Selected program and reference codec assets match; decoder runtime, hardware, rights and PCM NOT verified.')
