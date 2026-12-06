#!/usr/bin/env python3
"""Generate NekoSpeak's Chinese G2P data assets from upstream sources.

Run inside the oracle venv (see scripts/g2p/oracle_env.sh):

    scripts/g2p/oracle_env.sh
    /tmp/misaki-oracle/bin/python scripts/g2p/gen_zh_assets.py

Why this exists
---------------
`misaki/zh.py` (`legacy_call`, which is what Kokoro-82M uses since it passes
`version=None`) is a three-stage pipeline:

    cn2an.transform(text, 'an2cn')  ->  map_punctuation  ->  jieba.lcut + lazy_pinyin

The app previously shipped `assets/zh_pinyin.txt` (169 KB of char -> single reading) and
`assets/zh_pinyin_phrases.txt` (278 BYTES), with no jieba dictionary at all, and looked
pinyin up **character by character**. That silently mis-reads every polyphonic character,
which in Chinese is not a subtle error:

    银行  charwise  yin2 xing2   <- WRONG      wordwise  yin2 hang2   (bank)
    行列  charwise  xing2 lie4   <- WRONG      wordwise  hang2 lie4   (row/column)
    行长  charwise  xing2 zhang3 <- WRONG      wordwise  hang2 zhang3 (bank president)

The fix is to ship upstream's actual data:
  * 41,923 character readings  (pypinyin `pinyin_dict`)
  * 47,111 phrase overrides    (pypinyin `phrases_dict`)  <- what disambiguates 银行
  * 349,046 jieba words        (jieba `dict.txt`)         <- word segmentation

Outputs (all line-oriented so Kotlin can stream-parse them):
  assets/misaki/zh/pinyin_dict.txt    U+XXXX <TAB> reading[,reading...]
  assets/misaki/zh/phrases_dict.txt   word   <TAB> pinyin pinyin ...      (per character)
  assets/misaki/zh/jieba_dict.txt     word freq tag                        (jieba native)

All readings are emitted in pypinyin's **TONE3** style with `neutral_tone_with_five=True`
('yin2', 'hang2', neutral '5'). That is exactly what upstream `ZHG2P.word2ipa` feeds to
`pinyin_to_ipa`:

    lazy_pinyin(w, style=Style.TONE3, neutral_tone_with_five=True)

Doing the conversion here, with pypinyin itself, means the Kotlin side never has to
re-implement tone-mark -> tone-number logic -- one less place for an invisible
off-by-one-character bug.
"""

import os
import sys

REPO = os.environ.get("NEKOSPEAK_REPO", "/home/siva/Projects/NekoSpeak")
OUT_DIR = os.path.join(REPO, "app/src/main/assets/misaki/zh")


def main() -> int:
    import jieba
    from pypinyin import Style, lazy_pinyin, pinyin, pinyin_dict, phrases_dict

    os.makedirs(OUT_DIR, exist_ok=True)

    char_dict = pinyin_dict.pinyin_dict
    phrase_dict = phrases_dict.phrases_dict

    # --- character readings: codepoint -> "reading,reading,..." in TONE3, order kept ---
    char_path = os.path.join(OUT_DIR, "pinyin_dict.txt")
    skipped = 0
    with open(char_path, "w", encoding="utf-8", newline="\n") as fh:
        for code, _readings in sorted(char_dict.items()):
            ch = chr(code)
            try:
                readings = pinyin(ch, style=Style.TONE3, neutral_tone_with_five=True, heteronym=True)[0]
            except Exception:
                readings = []
            if not readings:
                skipped += 1
                continue
            fh.write(f"U+{code:04X}\t{','.join(readings)}\n")

    # --- phrase overrides: word -> "py1 py2 ..." one syllable per source character ---
    phrase_path = os.path.join(OUT_DIR, "phrases_dict.txt")
    written = 0
    with open(phrase_path, "w", encoding="utf-8", newline="\n") as fh:
        for word in phrase_dict:
            # Ask pypinyin for the exact readings upstream would use for this word.
            syls = lazy_pinyin(word, style=Style.TONE3, neutral_tone_with_five=True)
            if len(syls) != len(word):
                continue
            fh.write(f"{word}\t{' '.join(syls)}\n")
            written += 1

    # --- jieba dictionary, verbatim ---
    jieba_path = os.path.join(OUT_DIR, "jieba_dict.txt")
    with jieba.get_dict_file() as src, open(jieba_path, "wb") as dst:
        dst.write(src.read())

    for path in (char_path, phrase_path, jieba_path):
        size = os.path.getsize(path)
        lines = sum(1 for _ in open(path, "rb"))
        print(f"{size/1024/1024:6.2f} MB  {lines:>7} lines  {os.path.relpath(path, REPO)}")

    print(f"phrase entries written: {written} of {len(phrase_dict)}")
    print(f"char entries skipped (no reading): {skipped}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
