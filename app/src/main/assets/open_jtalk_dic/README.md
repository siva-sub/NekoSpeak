# Open J Talk Binary Dictionary

Open J Talk data for the vendored JNI frontend (`app/src/main/cpp/openjtalk_wrapper.c`,
loaded via `libopenjtalkjni.so`). Extracted to `filesDir/open_jtalk_dic/` on first use by
`OpenJtalkWrapper`.

## Installed Files

| File | Size (bytes) | sha256 |
|------|-------------:|--------|
| `sys.dic` | 103073776 | `49bb7ae70f373e99801ed1c8a9e68a2678947c8a49f7cd176bbd2d37b93f10e3` |
| `matrix.bin` | 3792262 | `62fd16b4f64c851d5dc352ef0d5740c5fc83ddc7c203b2b0b1fc5271969a14ce` |
| `char.bin` | 262496 | `888ee94c5a8a7a26d24ab3f1b7155441351954fd51ea06b4a2f78bd742492b2f` |
| `unk.dic` | 5690 | `ce97851ecda075914fa3ffe7294a1ab34ee4f6d56ba6bf9197d74143b5dffbfe` |

## Provenance

Compiled by `scripts/g2p/gen_ja_openjtalk_dict.sh` from the source committed in this repo at
`app/src/main/assets/open_jtalk-1.11/mecab-naist-jdic/` (`naist-jdic.csv`, `matrix.def`,
`char.def`, `unk.def`), using the host `mecab-dict-index` built from the vendored MeCab in
`app/src/main/cpp/open_jtalk/` (`CMakeLists.host.txt`, MeCab `DIC_VERSION=102`, `MECAB_UTF8_USE_ONLY`).

The four files are NOT hand-editable. Rebuild with:

```
scripts/g2p/gen_ja_openjtalk_dict.sh
```

### Why the accent columns matter

Open J Talk's NJD passes (`njd_set_pronunciation`, `njd_set_accent_phrase`,
`njd_set_accent_type`, `njd_set_long_vowel`) require the `accent` (`n/m`) and `chain_rule`
(`C1`…) columns that Open J Talk's NAIST-JDIC carries after the reading/pronunciation:

```
世界,<left>,<right>,<cost>,名詞,一般,*,*,*,*,世界,セカイ,セカイ,1/3,C1
```

An earlier revision of these assets was a plain MeCab NAIST-JDIC (`世界,...,セカイ,セカイ,,` —
no accent/chain columns). With it, every kanji node collapses to `read=pron="、" pos=記号`, so
the frontend could not read kanji at all. This dictionary replaces that one.

### Reproducibility / integrity

`matrix.bin`, `char.bin` and `unk.dic` are byte-identical (sha256) to the canonical
`open_jtalk_dic_utf_8-1.11` shipped by `pyopenjtalk` 0.4.1 (r9y9/open_jtalk 1.11).
`sys.dic` has the same size (103073776) with an equivalent double-array layout; its content was
verified by running the same NJD pipeline (`世界 -> セカイ`, `東京 -> トウキョウ/トーキョー`,
`新聞 -> シンブン`, `がっこう -> ガッコウ/ガッコー`), not by hash.
