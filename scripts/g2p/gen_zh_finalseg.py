#!/usr/bin/env python3
"""Emit jieba's `finalseg` HMM emit table as a NekoSpeak asset.

    /tmp/misaki-oracle/bin/python scripts/g2p/gen_zh_finalseg.py

`jieba.__cut_DAG` hands every run of single-character words to `finalseg.cut`, a B/M/E/S
Viterbi. Without it, segmentation of unknown sequences differs from Python jieba, which
shifts word-boundary spaces and can drop syllables.

`start_P` (4 numbers) and `trans_P` (8 numbers) are inlined in JiebaSegmenter.kt; the
35,224-entry emit table is too large for source and ships as an asset.

Output: assets/misaki/zh/finalseg_emit.txt   state <TAB> char <TAB> logprob
"""

import io
import os

import jieba.finalseg as fs

REPO = os.environ.get("NEKOSPEAK_REPO", "/home/siva/Projects/NekoSpeak")
OUT = os.path.join(REPO, "app/src/main/assets/misaki/zh/finalseg_emit.txt")


def main() -> int:
    n = 0
    with io.open(OUT, "w", encoding="utf-8", newline="\n") as fh:
        for state in ("B", "E", "M", "S"):
            for ch, prob in sorted(fs.emit_P[state].items()):
                fh.write(f"{state}\t{ch}\t{prob!r}\n")
                n += 1
    print(f"{os.path.getsize(OUT)/1024:.1f} KB  {n} entries  {os.path.relpath(OUT, REPO)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
