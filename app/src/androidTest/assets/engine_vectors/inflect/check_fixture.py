"""Host-only synthetic integrity tests. No model bytes or inference."""
import hashlib
import json
from pathlib import Path
import sys
import tempfile
import unittest

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[6] / 'tools/models'))
from verify_inflect import MANIFEST, MANIFEST_SHA256, verify


class PackageChecks(unittest.TestCase):
    def test_synthetic(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            sample = b'hello'
            path = root / 'synthetic.txt'
            raw = json.dumps({'files': {path.name: {'bytes': len(sample), 'sha256': hashlib.sha256(sample).hexdigest()}}}).encode()
            (root / MANIFEST).write_bytes(raw)
            pin = hashlib.sha256(raw).hexdigest()
            with self.assertRaisesRegex(ValueError, 'missing'):
                verify(root, pin)
            path.write_bytes(sample)
            self.assertEqual(verify(root, pin), 1)
            path.write_bytes(b'HELLO')
            with self.assertRaisesRegex(ValueError, 'mismatch'):
                verify(root, pin)
            with self.assertRaisesRegex(ValueError, 'pinned manifest'):
                verify(root, MANIFEST_SHA256)


if __name__ == '__main__':
    unittest.main()
