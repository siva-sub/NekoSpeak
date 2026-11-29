"""Project existing independent upstream goldens into the Android entry-point test (no app execution)."""
import json
from pathlib import Path

root = Path(__file__).resolve().parents[1]
reference = root / "app/src/test/resources/g2p"
rows = []


def add(lang, name, subset=lambda x: x):
    for row in subset(json.loads((reference / (name + "_fixtures.json")).read_text())):
        rows.append({"lang": lang, "text": row.get("text", row.get("input")),
                     "phones": row.get("phonemes", row.get("expected"))})


add("en-us", "en")  # all POS/heteronym sentences
add("en-us", "en_punct")  # all currency, punctuation and abbreviation sentences
add("zh", "zh")  # polyphonic Han, numerals and punctuation
add("vi", "vi", lambda corpus: corpus[:12])  # names, tones, multisyllable words
add("he", "he", lambda corpus: corpus["cases"][:8])  # vowel marks + explicit stress
add("ja", "ja", lambda corpus: corpus["derivable"][:8])
# These established upstream readings need lexical context, not just the raw kana.
add("ja", "ja", lambda corpus: [r for r in corpus["knownDivergent"] if r["text"] in ("こんにちは", "ありがとう", "がっこう")])
fixture = {"misaki_revision": "fba1236595f2d2bf21d414ba6e57d25256afada3", "cases": rows}
out = root / "app/src/androidTest/assets/misaki_fixtures/shipping_audit.json"
out.write_text(json.dumps(fixture, ensure_ascii=False, indent=2) + "\n")
print(f"{len(rows)} independent reference cases")
