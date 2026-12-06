#!/usr/bin/env python3
"""Generate the Japanese kanji-bridge fixtures.

The bridge is: kanji text -> Open J Talk kana -> misaki cutlet port -> phonemes.
Open J Talk replaces unidic as the kanji *reader*; cutlet remains the phonemizer, because
Kokoro's `j` voices use cutlet. This script records the ground truth for both halves:

  * `nodes`    - Open J Talk's per-node pronunciation (`pron`, falling back to `read`), i.e.
                 exactly what the app's JNI `textToKanaNative` returns, space-joined.
  * `phonemes` - upstream misaki cutlet's literal phonemization of the original text
                 (`ja.JAG2P(version='cutlet')`, misaki @ fba1236595f2d2bf21d414ba6e57d25256afada3).

Values are emitted as JSON (never hand-typed) because several phonemes are look-alike
codepoints (ɕ/ɯ/ɴ/ɡ/ʔ/ʨ/ɲ/ŋ/β/ː).

Requires the oracle venv (`scripts/g2p/oracle_env.sh`): python 3.12 + misaki[ja] + pyopenjtalk.

    /tmp/oracle312/bin/python scripts/g2p/gen_ja_kanji_bridge_fixtures.py
"""
import json
import os
import sys
import warnings

warnings.filterwarnings("ignore")

CASES = ["世界", "東京", "新聞", "がっこう", "こんにちは世界"]
DIVERGENT = ["日本語"]

OUT = "app/src/androidTest/assets/misaki_fixtures/ja_kanji_bridge_fixtures.json"


def node_pronunciations(text):
    """Open J Talk per-node `pron` (fallback `read`), skipping nodes with no kana."""
    nodes = []
    for n in pyopenjtalk.run_frontend(text):
        kana = n.get("pron") or n.get("read")
        if kana and kana != "*":
            nodes.append(kana)
    return nodes


def main():
    global pyopenjtalk
    import pyopenjtalk  # noqa: PLC0415  (import after warnings filter)

    sys.path.insert(0, "/tmp/upstream-misaki")
    from misaki import ja  # noqa: PLC0415

    cutlet = ja.JAG2P(version="cutlet")

    def entry(text):
        nodes = node_pronunciations(text)
        phonemes, _ = cutlet(text)
        return {
            "input": text,
            "nodes": nodes,
            "reading": " ".join(nodes),
            "phonemes": phonemes,
        }

    doc = {
        "source": (
            "nodes: pyopenjtalk 0.4.1 (open_jtalk_dic_utf_8-1.11); "
            "phonemes: misaki@fba12365 ja.JAG2P(version='cutlet')"
        ),
        "cases": [entry(t) for t in CASES],
        "knownDivergent": [entry(t) for t in DIVERGENT],
    }

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as fh:
        json.dump(doc, fh, ensure_ascii=False, indent=2)
        fh.write("\n")
    print("wrote", OUT)
    for e in doc["cases"] + doc["knownDivergent"]:
        print(f"  {e['input']}  reading=[{e['reading']}]  phonemes=[{e['phonemes']}]")


if __name__ == "__main__":
    main()
