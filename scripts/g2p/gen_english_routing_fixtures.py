#!/usr/bin/env python3
"""Run pinned Misaki, not a hand-transcribed approximation, for Android routing QA.

Use scripts/g2p/oracle_env.sh's Python 3.12 environment and Misaki
fba1236595f2d2bf21d414ba6e57d25256afada3. Includes both optional BART and
Misaki's supported eSpeak fallback so tests identify which path they exercised.
"""
import json
from pathlib import Path

from misaki import en, espeak

CASES = [
    "NekoSpeak", "nekospeak", "Neko Speak", "Hello, I am NekoSpeak.",
    "I read the book yesterday.", "I will read the book tomorrow.",
    "The wind will wind the clock.",
]

rows = []
for british in (False, True):
    for fallback_name in ("espeak", "bart"):
        fallback = espeak.EspeakFallback(british) if fallback_name == "espeak" else en.FallbackNetwork(british)
        g2p = en.G2P(british=british, fallback=fallback)
        for text in CASES:
            phonemes, _ = g2p(text)
            rows.append(dict(language="en-gb" if british else "en-us", fallback=fallback_name, text=text, phonemes=phonemes))

root = Path(__file__).resolve().parents[2]
target = root / "app/src/androidTest/assets/misaki_fixtures/english_routing.json"
target.write_text(json.dumps({
    "misaki_revision": "fba1236595f2d2bf21d414ba6e57d25256afada3",
    "cases": rows,
}, ensure_ascii=False, indent=2) + "\n")
print(f"Wrote {len(rows)} executed-upstream cases to {target}")
