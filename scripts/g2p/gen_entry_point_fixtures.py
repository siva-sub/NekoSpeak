#!/usr/bin/env python3
"""Small device-entry-point corpus; run with the oracle_env.sh Python environment.

The test must compare Phonemizer.phonemize(), not just the pure mapping classes.
Japanese cases reuse misaki_fixtures/ja_kanji_bridge_fixtures.json.
"""
import json
import os
import sys
from pathlib import Path

sys.path.insert(0, os.environ.get("MISAKI_REPO", "/tmp/upstream-misaki"))
from misaki.espeak import EspeakG2P
from misaki.zh import ZHG2P

CORPUS = [
    ("hi", "नमस्ते"),
    ("ar", "مرحبا"),
    ("ru", "привет"),
    ("el", "γεια"),
    ("es", "hola"),
    ("zh", "世界"),
]
cases = []
for language, text in CORPUS:
    g2p = ZHG2P(version=None) if language == "zh" else EspeakG2P(language=language)
    cases.append({"language": language, "text": text, "phonemes": g2p(text)[0]})

root = Path(__file__).resolve().parents[2]
out = root / "app/src/androidTest/assets/misaki_fixtures/entry_point_fixtures.json"
out.parent.mkdir(parents=True, exist_ok=True)
out.write_text(json.dumps({
    "source": "misaki@fba1236595f2d2bf21d414ba6e57d25256afada3; EspeakG2P and ZHG2P(version=None)",
    "cases": cases,
}, ensure_ascii=False, indent=2) + "\n")
print(out)
for case in cases:
    print(case)
