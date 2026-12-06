#!/usr/bin/env python3
"""Emit pypinyin's authoritative strict syllable split for NekoSpeak.

    /tmp/misaki-oracle/bin/python scripts/g2p/gen_zh_syllables.py

Upstream `misaki.transcription` resolves each syllable with
    to_initials(syl, strict=True)
    to_finals(syl, strict=True, v_to_u=True)
which applies pypinyin's contractions (iu->iou, ui->uei, un->uen) and the ü forms.

Re-implementing those rules by hand caused a silent, wide-reaching bug: `jiu3` resolved to
final "iu", which is not a FINAL_MAPPING key, so `py2ipa` returned "" and the whole syllable
vanished from the phoneme stream (affecting jiu/liu/niu/hui/gui/dun/lun/jun/jue/juan/...).

Output: assets/misaki/zh/pinyin_syllables.txt    syllable <TAB> initial|_ <TAB> final
"""

import io
import os

from pypinyin.contrib.tone_convert import to_finals, to_initials

REPO = os.environ.get("NEKOSPEAK_REPO", "/home/siva/Projects/NekoSpeak")
ASSETS = os.path.join(REPO, "app/src/main/assets/misaki/zh")
OUT = os.path.join(ASSETS, "pinyin_syllables.txt")


def base_syllables() -> set:
    """Every base syllable (tone digit stripped) occurring in the shipped readings."""
    bases = set()
    for name in ("pinyin_dict.txt", "phrases_dict.txt"):
        path = os.path.join(ASSETS, name)
        with io.open(path, encoding="utf-8") as fh:
            for line in fh:
                tab = line.find("\t")
                if tab <= 0:
                    continue
                for reading in line[tab + 1:].replace(" ", ",").split(","):
                    reading = reading.strip()
                    if reading:
                        bases.add(reading[:-1] if reading[-1].isdigit() else reading)
    return bases


def main() -> int:
    bases = base_syllables()
    with io.open(OUT, "w", encoding="utf-8", newline="\n") as fh:
        for b in sorted(bases):
            initial = to_initials(b, strict=True)
            final = to_finals(b, strict=True, v_to_u=True)
            fh.write(f"{b}\t{initial if initial else '_'}\t{final}\n")
    print(f"{os.path.getsize(OUT)} bytes  {len(bases)} syllables  {os.path.relpath(OUT, REPO)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
