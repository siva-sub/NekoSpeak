"""Validate the reviewed, pinned eSpeakEdit source tree before the F-Droid scan."""
import hashlib
from collections import Counter
from pathlib import Path
import sys

root = Path(sys.argv[1])
digest = hashlib.sha256()
counts = Counter()
for path in sorted(root.rglob("*")):
    rel = path.relative_to(root)
    if path.is_symlink():
        sys.exit(f"Unexpected symlink in phsource: {rel}")
    if path.is_dir():
        continue
    if not path.is_file() or path.stat().st_mode & 0o111:
        sys.exit(f"Unexpected executable or special file in phsource: {rel}")
    data = path.read_bytes()
    if len(rel.parts) == 1 or rel.parts[0] in ("mbrola", "envelope"):
        if any(c < 32 and c not in (9, 10, 13) for c in data):
            sys.exit(f"Expected a phoneme definition, mapping or envelope text file: {rel}")
        kind = "text"
    elif path.suffix == ".wav" and data[:4] == b"RIFF" and data[8:12] == b"WAVE":
        kind = "WAVE"
    elif not path.suffix and data[:8] in (b"SPECTSEQ", b"SPECTSQ2"):
        kind = data[:8].decode("ascii")
    else:
        sys.exit(f"Unrecognized eSpeak source format or path: {rel}")
    counts[kind] += 1
    digest.update(rel.as_posix().encode() + bytes([0]) + hashlib.sha256(data).digest())

# Includes each relative path and complete content, not merely file headers or counts.
expected = {"text": 214, "WAVE": 203, "SPECTSEQ": 411, "SPECTSQ2": 497}
if counts != expected or digest.hexdigest() != "11c4889c6623ea7730dd5ef3d2b518c823308760b2fa7b4cf1f7bd70d2446ccd":
    sys.exit(f"Changed phsource inventory: {dict(counts)}, SHA-256 {digest.hexdigest()}; review before updating")
print(f"Verified pinned eSpeak source: {dict(counts)}, SHA-256 {digest.hexdigest()}")
