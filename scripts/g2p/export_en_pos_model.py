#!/usr/bin/env python3
"""Regenerate `assets/misaki/pos/en_pos_{tagger.bin,meta.json}` from executed spaCy.

    /tmp/oracle312/bin/python scripts/g2p/export_en_pos_model.py          # verify only
    /tmp/oracle312/bin/python scripts/g2p/export_en_pos_model.py --write

`PosTagger.kt` is a pure-Kotlin port of the ONLY part of `en_core_web_sm` that upstream
`misaki/en.py` consumes (`spacy.load(..., enable=['tok2vec','tagger'])`, reading `token.tag_`).
The port needs the weights in one flat float32 blob plus a small index, so this script reads
them straight off the loaded model — nothing is transcribed.

Nothing here is hand-maintained:
  * tensors  — `tok2vec`'s 6 HashEmbed tables, the embedding Maxout+LayerNorm, the 4
    `MaxoutWindowEncoder` residual blocks (Maxout+LayerNorm each) and the tagger's softmax
    linear layer, in the order `PosTagger.kt` reads them.
  * attrs/rows/width — the tok2vec config.
  * seeds    — each HashEmbed's `seed` (`MultiHashEmbed` starts at 7 and increments).
  * labels   — `tagger.labels`.
  * symbols  — `spacy.symbols.IDS` (used to hash the `SPACY`/`IS_SPACE`-style names).
  * normExceptions — `spacy.lang.norm_exceptions.BASE_NORMS` plus, for every tokenizer
    exception token whose ORTH is not a plain word, that token's NORM. Plain words normalize
    to lowercase anyway, so those entries would be no-ops.
"""

import argparse
import io
import json
import os
import sys

import numpy as np
import spacy
from spacy.symbols import IDS as SYMBOL_IDS
from spacy.symbols import NORM, ORTH
from spacy.lang.norm_exceptions import BASE_NORMS

REPO = os.environ.get("NEKOSPEAK_REPO", os.getcwd())
ASSET_DIR = os.path.join(REPO, "app/src/main/assets/misaki/pos")
BIN_NAME = "en_pos_tagger.bin"
META_NAME = "en_pos_meta.json"
META_VERSION = 1


def nodes(model):
    yield model
    for layer in model.layers:
        yield from nodes(layer)


def collect():
    nlp = spacy.load("en_core_web_sm")
    tok2vec = nlp.get_pipe("tok2vec").model
    tagger = nlp.get_pipe("tagger")

    cfg = nlp.config["components"]["tok2vec"]["model"]
    attrs = list(cfg["embed"]["attrs"])
    rows = list(cfg["embed"]["rows"])
    width = int(cfg["encode"]["width"])

    walk = list(nodes(tok2vec))
    hashembeds = [n for n in walk if n.name == "hashembed"]
    maxouts = [n for n in walk if n.name == "maxout"]
    layernorms = [n for n in walk if n.name == "layernorm"]
    softmax = [n for n in nodes(tagger.model) if n.name == "softmax"]
    depth = int(cfg["encode"]["depth"])
    assert len(hashembeds) == len(attrs), (len(hashembeds), len(attrs))
    assert len(maxouts) == len(layernorms) == depth + 1, (len(maxouts), len(layernorms), depth)
    assert len(softmax) == 1, len(softmax)

    tensors = []
    for i, hb in enumerate(hashembeds):
        tensors.append(("embed%d" % i, np.asarray(hb.get_param("E"), dtype="<f4")))
    tensors.append(("embedMaxoutW", np.asarray(maxouts[0].get_param("W"), dtype="<f4")))
    tensors.append(("embedMaxoutB", np.asarray(maxouts[0].get_param("b"), dtype="<f4")))
    tensors.append(("embedLnG", np.asarray(layernorms[0].get_param("G"), dtype="<f4")))
    tensors.append(("embedLnB", np.asarray(layernorms[0].get_param("b"), dtype="<f4")))
    for i in range(depth):
        tensors.append(("cnn%dW" % i, np.asarray(maxouts[i + 1].get_param("W"), dtype="<f4")))
        tensors.append(("cnn%dB" % i, np.asarray(maxouts[i + 1].get_param("b"), dtype="<f4")))
        tensors.append(("cnn%dG" % i, np.asarray(layernorms[i + 1].get_param("G"), dtype="<f4")))
        tensors.append(("cnn%db" % i, np.asarray(layernorms[i + 1].get_param("b"), dtype="<f4")))
    tensors.append(("tagW", np.asarray(softmax[0].get_param("W"), dtype="<f4")))
    tensors.append(("tagB", np.asarray(softmax[0].get_param("b"), dtype="<f4")))

    norm_exceptions = {k: v for k, v in BASE_NORMS.items()}
    for subs in nlp.Defaults.tokenizer_exceptions.values():
        for sub in subs:
            if NORM in sub and any(not c.isalpha() for c in sub[ORTH]):
                norm_exceptions[sub[ORTH]] = sub[NORM]

    meta_tensors = []
    offset = 0
    blob = bytearray()
    for name, arr in tensors:
        meta_tensors.append({"name": name, "offset": offset, "shape": list(arr.shape)})
        blob += arr.tobytes()
        offset += arr.size * 4

    meta = {
        "version": META_VERSION,
        "attrs": attrs,
        "rows": [int(r) for r in rows],
        "width": width,
        "seeds": [int(hb.attrs["seed"]) for hb in hashembeds],
        "labels": list(tagger.labels),
        "symbols": {k: int(v) for k, v in SYMBOL_IDS.items() if k},
        "normExceptions": norm_exceptions,
        "tensors": meta_tensors,
    }
    return bytes(blob), meta, nlp


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--write", action="store_true", help="overwrite the bundled assets")
    args = parser.parse_args()

    blob, meta, nlp = collect()
    meta_json = json.dumps(meta, indent=1, ensure_ascii=False)

    bin_path = os.path.join(ASSET_DIR, BIN_NAME)
    meta_path = os.path.join(ASSET_DIR, META_NAME)

    if args.write:
        os.makedirs(ASSET_DIR, exist_ok=True)
        with open(bin_path, "wb") as fh:
            fh.write(blob)
        with io.open(meta_path, "w", encoding="utf-8") as fh:
            fh.write(meta_json)
        print("wrote %s (%d bytes) and %s" % (bin_path, len(blob), meta_path))
        return 0

    ok = True
    with open(bin_path, "rb") as fh:
        current = fh.read()
    if current == blob:
        print("OK   %s is byte-identical (%d bytes)" % (BIN_NAME, len(blob)))
    else:
        ok = False
        print("FAIL %s differs (%d vs %d bytes)" % (BIN_NAME, len(current), len(blob)))
    with io.open(meta_path, encoding="utf-8") as fh:
        current_meta = json.load(fh)
    if current_meta == meta:
        print("OK   %s matches semantically" % META_NAME)
    else:
        ok = False
        print("FAIL %s differs" % META_NAME)
        for key in sorted(set(current_meta) | set(meta)):
            if current_meta.get(key) != meta.get(key):
                print("       key %r" % key)
    print("model: spacy %s / en_core_web_sm %s" % (spacy.__version__, nlp.meta.get("version")))
    return 0 if ok else 1


if __name__ == "__main__":
    raise SystemExit(main())
