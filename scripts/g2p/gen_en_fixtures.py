#!/usr/bin/env python3
"""Dump ground-truth English phonemes from upstream misaki for the Kotlin port to match.

    /tmp/misaki-oracle/bin/python scripts/g2p/gen_en_fixtures.py

Upstream `misaki/en.py` G2P loads spaCy `en_core_web_sm` with `enable=['tok2vec','tagger']`
— i.e. only POS tags are consumed (`tk.tag_`, `tk.text`, `tk.whitespace_`). NekoSpeak's port
substitutes a regex heuristic (`G2P.simpleTokenize` + `guessTag`), which cannot resolve
context-dependent POS such as the heteronym 'read' (VBD vs VB).

`torch` / `transformers` are stubbed because they are only needed by the BART
`FallbackNetwork`, which NekoSpeak already ports separately as `misaki/BartFallback.kt`
(ONNX). With `fallback=None` the tagger + Lexicon path is fully exercised.
"""

import io
import json
import os
import sys
import types

sys.path.insert(0, "/tmp/upstream-misaki")

# --- stub torch / transformers (BART FallbackNetwork only; ported separately) ---
if "torch" not in sys.modules:
    torch = types.ModuleType("torch")

    class _NoTorch:
        def __init__(self, *a, **k):
            raise RuntimeError("torch is stubbed in the oracle harness")

    torch.Tensor = _NoTorch
    torch.tensor = lambda *a, **k: _NoTorch()
    torch.no_grad = lambda: None
    torch.nn = types.ModuleType("torch.nn")
    torch.nn.functional = types.ModuleType("torch.nn.functional")
    sys.modules["torch"] = torch

if "transformers" not in sys.modules:
    tr = types.ModuleType("transformers")
    tr.BartForConditionalGeneration = _NoTorch
    tr.BartTokenizer = _NoTorch
    sys.modules["transformers"] = tr

from misaki.en import G2P  # noqa: E402

CORPUS = [
    "I read the book yesterday.",
    "He will read it again.",
    "The wind will wind the clock.",
    "I object to that object.",
    "Please record the record.",
    "She refused to refuse the offer.",
    "They use the use of it.",
    "A minute detail in a minute.",
    "I live in London.",
    "A bass guitar and a bass fish.",
]

class _NullFallback:
    """Upstream `G2P.__init__` constructs FallbackNetwork whenever `fallback` is falsy, and
    that pulls in torch + the BART weights. We pass a no-op so only the spaCy tagger +
    Lexicon path runs — the BART fallback is ported separately as misaki/BartFallback.kt."""

    def __call__(self, token):
        return None, None


REPO = os.environ.get("NEKOSPEAK_REPO", "/home/siva/Projects/NekoSpeak")
OUT = os.path.join(REPO, "app/src/test/resources/g2p/en_fixtures.json")


def main() -> int:
    g = G2P(british=False, fallback=_NullFallback(), unk="")
    out = []
    for text in CORPUS:
        doc = g.nlp(text)
        tags = [(t.text, t.tag_) for t in doc]
        phonemes, _ = g(text)
        out.append({"text": text, "tags": tags, "phonemes": phonemes})
        print(f"{text}\n  tags: {tags}\n  ps  : {phonemes}")
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with io.open(OUT, "w", encoding="utf-8") as fh:
        json.dump(out, fh, ensure_ascii=False, indent=1)
    print(f"\nwrote {os.path.relpath(OUT, REPO)} ({len(out)} fixtures)")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
