#!/usr/bin/env python3
"""Generate Misaki reference fixture corpora for Android instrumentation tests.

This script runs the upstream Python reference implementation and writes golden
fixtures consumed by:
  - ZhTextNormalizerInstrumentedTest
  - ViTextNormalizerInstrumentedTest
  - EnLexiconReferenceInstrumentedTest
"""

from __future__ import annotations

import argparse
import json
import sys
import types
from pathlib import Path


ZH_INPUTS = [
    "電腦軟體",
    "臺灣在2024年",
    "ＡＢＣ",
    "１２３",
    "2024-01-31",
    "2024/01/31",
    "24年2月3日",
    "12:30",
    "08:03:05",
    "8:30-12:30",
    "1/2",
    "3.5%",
    "-10",
    "3~5",
    "10-20",
    "12345",
    "0.25",
    "3+个",
    "5多个",
    "13800138000",
    "+8613800138000",
    "010-12345678",
    "400-123-4567",
    "-3°C",
    "12摄氏度",
    "5kg",
    "10m2",
    "①②③④⑤⑩",
    "αβγδ",
    "θλπω",
    "εζηικμνξρστυφχψ",
    "【测试】（样例）#1",
]


VI_INPUTS = [
    "v/v kế hoạch",
    "TP.HCM",
    "12/04/2024",
    "20kg",
    "100$",
    "3x4",
    "điện_thoại/laptop",
    "03-12345678",
    "Q.1",
    "5km",
    "2m",
    "15%",
    "A.I",
    "dr. nguyễn",
]


EN_CASES = [
    {"word": "hello", "tag": "NN", "future_vowel": None, "future_to": False},
    {"word": "world", "tag": "NN", "future_vowel": None, "future_to": False},
    {"word": "the", "tag": "DT", "future_vowel": True, "future_to": False},
    {"word": "the", "tag": "DT", "future_vowel": False, "future_to": False},
    {"word": "to", "tag": "TO", "future_vowel": True, "future_to": False},
    {"word": "to", "tag": "TO", "future_vowel": False, "future_to": False},
    {"word": "in", "tag": "IN", "future_vowel": None, "future_to": False},
    {"word": "used", "tag": "VBD", "future_vowel": False, "future_to": True},
    {"word": "used", "tag": "VBD", "future_vowel": False, "future_to": False},
    {"word": "a", "tag": "DT", "future_vowel": None, "future_to": False},
    {"word": "A", "tag": "NNP", "future_vowel": None, "future_to": False},
    {"word": "am", "tag": "VBP", "future_vowel": False, "future_to": False},
    {"word": "an", "tag": "DT", "future_vowel": None, "future_to": False},
    {"word": "by", "tag": "RB", "future_vowel": None, "future_to": False},
    {"word": "%", "tag": "SYM", "future_vowel": None, "future_to": False},
    {"word": "vs", "tag": "IN", "future_vowel": None, "future_to": False},
]


def install_en_import_stubs() -> None:
    """Stub heavy optional modules imported by misaki.en."""
    if "spacy" not in sys.modules:
        sys.modules["spacy"] = types.ModuleType("spacy")

    if "torch" not in sys.modules:
        torch_stub = types.ModuleType("torch")
        torch_stub.cuda = types.SimpleNamespace(is_available=lambda: False)
        sys.modules["torch"] = torch_stub

    if "transformers" not in sys.modules:
        transformers_stub = types.ModuleType("transformers")

        class _BartForConditionalGeneration:
            @classmethod
            def from_pretrained(cls, *_args, **_kwargs):
                return cls()

        transformers_stub.BartForConditionalGeneration = _BartForConditionalGeneration
        sys.modules["transformers"] = transformers_stub


def write_json(path: Path, rows: list[dict]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(rows, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def normalize_zh_output(value):
    if isinstance(value, list):
        if not value:
            return ""
        return "".join(str(part) for part in value)
    return str(value)


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate Misaki reference fixtures")
    parser.add_argument(
        "--repo-root",
        type=Path,
        default=Path(__file__).resolve().parents[1],
        help="Path to NekoSpeak repository root",
    )
    args = parser.parse_args()

    repo_root = args.repo_root.resolve()
    reference_root = repo_root / "reference" / "misaki"
    if not reference_root.exists():
        raise FileNotFoundError(f"Missing reference misaki directory: {reference_root}")

    sys.path.insert(0, str(reference_root))

    from misaki.zh_normalization.text_normalization import TextNormalizer
    from misaki.vi_cleaner.cleaner import ViCleaner

    install_en_import_stubs()
    from misaki.en import Lexicon, TokenContext

    zh_normalizer = TextNormalizer()
    vi_cleaner = ViCleaner()
    en_lexicon = Lexicon(british=False)

    zh_rows = [
        {"input": text, "expected": normalize_zh_output(zh_normalizer.normalize(text))}
        for text in ZH_INPUTS
    ]
    vi_rows = [{"input": text, "expected": vi_cleaner.clean_text(text)} for text in VI_INPUTS]

    en_rows = []
    for case in EN_CASES:
        ctx = TokenContext(future_vowel=case["future_vowel"], future_to=case["future_to"])
        expected, _rating = en_lexicon.get_word(case["word"], case["tag"], None, ctx)
        en_rows.append({**case, "expected": expected})

    fixtures_dir = repo_root / "app" / "src" / "androidTest" / "assets" / "misaki_fixtures"
    write_json(fixtures_dir / "zh_normalization_reference_generated.json", zh_rows)
    write_json(fixtures_dir / "vi_cleaner_reference_generated.json", vi_rows)
    write_json(fixtures_dir / "en_lexicon_reference_generated.json", en_rows)

    print(f"Generated {len(zh_rows)} ZH, {len(vi_rows)} VI, {len(en_rows)} EN fixtures")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
