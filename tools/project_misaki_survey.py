"""Build a deterministic test-only compressed survey from checked-in independent component goldens."""
import gzip
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "app/src/test/resources/g2p"
OUT = ROOT / "app/src/androidTest/assets/misaki_fixtures/corpus-survey.json.gz"
rows = []


def add(locale, suite, items):
    for obj in items:
        rows.append([locale, suite, obj.get("text", obj.get("input")), obj.get("phonemes", obj.get("expected"))])


def corpus(name):
    return json.loads((DATA / (name + "_fixtures.json")).read_text())


for name in ("en", "en_punct", "en_tokenizer"):
    add("en-us", name, corpus(name))
add("vi", "vi", corpus("vi"))
add("he", "he", corpus("he")["cases"])
for group in ("derivable", "knownDivergent"):
    add("ja", "ja_" + group, corpus("ja")[group])
add("zh", "zh", corpus("zh"))
add("ko", "ko_adapted", corpus("ko"))  # upstream jamo, mapped separately at comparison time
for lang, cases in corpus("espeak").items():
    add(lang, "espeak_" + lang, cases)
OUT.write_bytes(gzip.compress(json.dumps(rows, ensure_ascii=False, separators=(",", ":")).encode(), mtime=0))
print(f"{len(rows)} comparisons; {OUT.stat().st_size} bytes")
