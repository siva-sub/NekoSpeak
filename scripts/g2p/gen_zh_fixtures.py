#!/usr/bin/env python3
"""Dump ground-truth Chinese phonemes from upstream misaki for the Kotlin port to match.

Usage: /tmp/misaki-oracle/bin/python scripts/g2p/gen_zh_fixtures.py
Writes /tmp/zh_fixtures.json (consumed by ZhG2PParityTest generation).
"""
import sys, json
sys.path.insert(0, '/tmp/upstream-misaki')
from misaki.zh import ZHG2P
from misaki.transcription import pinyin_to_ipa

# Kokoro-82M constructs ZHG2P with version=None -> legacy_call path.
g = ZHG2P(version=None, en_callable=lambda s: s)

SENTENCES = [
    "银行", "行列", "行长", "行人",
    "我去银行取钱。",
    "今天天气很好。",
    "他是一九八零年出生的。",
    "你好，世界！",
    "北京是中国的首都。",
    "一共有三点五公斤。",
]
out = {"sentences": [], "syllables": []}
for s in SENTENCES:
    out["sentences"].append({"text": s, "phonemes": g(s)[0]})

# Per-syllable pinyin -> IPA + retone (the innermost unit of the port).
for py in ["yin2", "hang2", "xing2", "zhang3", "lie4", "ni3", "hao3", "shi4", "jie4",
           "zhong1", "guo2", "bei3", "jing1", "wu3", "er4", "san1", "wu3", "ling2", "de5"]:
    out["syllables"].append({"pinyin": py, "ipa": ZHG2P.py2ipa(py)})

json.dump(out, open('/tmp/zh_fixtures.json', 'w'), ensure_ascii=False, indent=1)
print(f"{len(out['sentences'])} sentences, {len(out['syllables'])} syllables")
for e in out["sentences"]:
    print(f"  {e['text']}\n    -> {e['phonemes']}")
