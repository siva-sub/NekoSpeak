#!/usr/bin/env python3
"""Stage pinned experimental bundles for device tests, not the production catalog.

Examples:
  python3 tools/models/fetch_models.py matcha_litert
  python3 tools/models/fetch_models.py matcha_litert --verify-only

Files are promoted from .part only after exact length and SHA-256 verification.
A cancelled or failed transfer can never look installed. Reruns resume partials.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen


def valid(path, artifact):
    if not path.is_file() or path.stat().st_size != artifact["size"]:
        return False
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest() == artifact["sha256"]


def fetch(artifact, target):
    target = Path(target)
    if valid(target, artifact):
        return
    target.parent.mkdir(parents=True, exist_ok=True)
    partial = target.with_name(target.name + ".part")
    for attempt in range(3):
        offset = partial.stat().st_size if partial.exists() else 0
        if offset >= artifact["size"]:
            if valid(partial, artifact):
                partial.replace(target)
                return
            partial.unlink()
            offset = 0
        headers = {"Accept-Encoding": "identity", "User-Agent": "NekoSpeak-model-tests/1.0"}
        if offset:
            headers["Range"] = f"bytes={offset}-"
        try:
            with urlopen(Request(artifact["url"], headers=headers), timeout=60) as response:
                status = response.status
                if status == 206:
                    match = re.fullmatch(r"bytes (\d+)-(\d+)/(\d+)", response.headers.get("Content-Range", ""))
                    if not match or int(match[1]) != offset or int(match[3]) != artifact["size"]:
                        raise ValueError("Invalid Content-Range")
                    mode = "ab"
                elif status == 200:
                    mode = "wb"  # Server ignored Range: never append a full response.
                    offset = 0
                else:
                    raise ValueError(f"Unexpected HTTP {status}")
                with partial.open(mode) as output:
                    written = offset
                    while block := response.read(1024 * 1024):
                        written += len(block)
                        if written > artifact["size"]:
                            raise ValueError("Response exceeds pinned size")
                        output.write(block)
            if not valid(partial, artifact):
                if partial.stat().st_size == artifact["size"]:
                    partial.unlink()  # Full-sized wrong hash cannot be resumed.
                raise ValueError("Size or SHA-256 mismatch")
            partial.replace(target)
            return
        except HTTPError as error:
            if error.code == 416:
                partial.unlink(missing_ok=True)
            elif error.code not in (408, 429, 500, 502, 503, 504):
                raise
            if attempt == 2:
                raise
        except (OSError, URLError, ValueError):
            if attempt == 2:
                raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("model")
    parser.add_argument("--root", type=Path, default=Path(".cache/model-integration/weights"))
    parser.add_argument("--verify-only", action="store_true")
    args = parser.parse_args()
    lock = json.loads(Path(__file__).with_name("models.lock.json").read_text())
    model = lock["models"][args.model]
    root = (args.root / args.model).resolve()
    for artifact in model["files"]:
        target = (root / artifact["path"]).resolve()
        if not target.is_relative_to(root):
            raise ValueError("Artifact path escapes bundle directory")
        if not args.verify_only:
            fetch(artifact, target)
        if not valid(target, artifact):
            raise SystemExit(f"NOT VERIFIED: {artifact['path']}")
        print(f"VERIFIED {args.model}/{artifact['path']} ({artifact['size']} bytes)", flush=True)


if __name__ == "__main__":
    main()
