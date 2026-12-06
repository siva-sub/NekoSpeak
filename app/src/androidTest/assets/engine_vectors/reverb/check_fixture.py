"""Synthetic bytes only; run directly from any directory."""
import hashlib
from pathlib import Path
import sys
import tempfile

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[6] / 'tools/models'))
from verify_reverb import COMMON, TARGETS, check

with tempfile.TemporaryDirectory() as tmp:
    root = Path(tmp)
    pins = {}
    for name in (TARGETS['vulkan'], TARGETS['qnn-v69'], *COMMON):
        path = root / name
        data = name.encode()
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
        pins[name] = {'size': len(data), 'sha256': hashlib.sha256(data).hexdigest()}
        if name.endswith('.json'):
            pins[name] = {'size': len(data), 'git_blob_sha1': hashlib.sha1(f'blob {len(data)}\0'.encode() + data).hexdigest()}
    assert not check(root, 'vulkan', pins) and not check(root, 'qnn-v69', pins)
    # The absent filename is expected to be inside this newly created temporary tree.
    wrong_target = dict(TARGETS)['qnn-v73']
    pins[wrong_target] = pins[TARGETS['qnn-v69']]
    assert check(root, 'qnn-v73', pins) == ['missing: ' + wrong_target]
    codec = root / 'codec/model.safetensors'
    assert codec.resolve() == root.resolve() / 'codec/model.safetensors'
    codec.unlink()
    assert check(root, 'vulkan', pins) == ['missing: codec/model.safetensors']
    codec.write_bytes(b'X' * pins['codec/model.safetensors']['size'])
    assert check(root, 'vulkan', pins) == ['wrong digest: codec/model.safetensors']
print('Synthetic inventories: Vulkan and QNN complete; wrong QNN program, absent codec and damaged codec rejected. No inference.')
