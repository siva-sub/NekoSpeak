#!/usr/bin/env python3
"""Verify pinned catalog structure and bundled voice bytes without downloading any ONNX graph."""
import hashlib
import json
from pathlib import Path

root = Path(__file__).resolve().parents[2] / "app/src/main/assets/piper"
index = (root / "voices.json").read_bytes()
assert hashlib.sha256(index).hexdigest() == "0a1f58eff60932df1e911ede1ea3bded87ae552d89df5ffff21832feaac556ca", "unexpected Piper revision"
voices = json.loads(index)
for key, voice in voices.items():
    (graph,) = [p for p in voice["files"] if p.endswith(".onnx")]
    files = voice["files"]
    assert voice["key"] == key and graph.endswith("/" + key + ".onnx")
    assert graph + ".json" in files and graph.rsplit("/", 1)[0] + "/MODEL_CARD" in files
    assert not Path(graph).is_absolute() and ".." not in Path(graph).parts
    assert key.startswith(voice["language"]["code"] + "-") and key.endswith("-" + voice["quality"])
    if key == "en_US-amy-low":
        for name in (graph, graph + ".json"):
            (path,) = root.rglob(Path(name).name)
            assert path.stat().st_size == files[name]["size_bytes"]
            assert hashlib.md5(path.read_bytes()).hexdigest() == files[name]["md5_digest"]
print(f"{len(voices)} verified catalog rows; {len({v['language']['code'] for v in voices.values()})} locales")
