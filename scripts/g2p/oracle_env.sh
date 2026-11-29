#!/usr/bin/env bash
# Reproducible G2P ground-truth oracle for NekoSpeak.
#
# Upstream pins (verified):
#   misaki  fba1236595f2d2bf21d414ba6e57d25256afada3  (v0.9.4)
#   kokoro  dfb907a02bba8152ca444717ca5d78747ccb4bec
#
# Purpose: run the REAL upstream G2P for every misaki language so the Kotlin ports can be
# diffed byte-for-byte instead of eyeballed. This has already caught bugs that are invisible
# in source (wrong combining marks, precomposed vs decomposed nasal vowels, a stale legacy
# Kokoro vocabulary, pypinyin contractions, jieba's missing finalseg stage).
#
# ---------------------------------------------------------------------------------------
# Python version matters, and this is not cosmetic:
#   * Python 3.14 (system default here) has NO wheels for `mojimoji` / `pyopenjtalk`, so
#     Japanese and Korean cannot be installed at all; `blis`/`thinc` also fail to build,
#     which silently blocks spaCy and therefore English.
#   * Python 3.12 has wheels for everything, so all 7 misaki languages load.
# `uv` downloads that interpreter, so this script needs no system Python 3.12.
# ---------------------------------------------------------------------------------------
#
# After this runs, all of these should import:
#   misaki.en  (spaCy en_core_web_sm tok2vec+tagger)
#   misaki.ja  (pyopenjtalk + bundled cutlet.py + num2kana.py)
#   misaki.zh  (pypinyin + jieba + cn2an + bundled zh_normalization/)
#   misaki.ko  (bundled g2pkc/)
#   misaki.vi  (bundled vi_cleaner/ + underthesea + vietnam_number)
#   misaki.he  (phonikud)
#   misaki.espeak (phonemizer + espeak-ng)
#
# DISK WARNING: do NOT put this venv under /tmp. On this machine /tmp is a 7.5 GB tmpfs,
# and this venv is ~6.4 GB (torch + transformers come in via misaki[en]). Building it in
# /tmp filled the filesystem to 97% and caused a hanging download in a parallel agent lane.
# It now defaults to $HOME/oracle312 and /tmp/oracle312 is a symlink to it so existing
# scripts keep working.
#
# Usage:
#   scripts/g2p/oracle_env.sh
#   "$HOME/oracle312/bin/python" scripts/g2p/gen_zh_fixtures.py
#
set -euo pipefail

VENV=${VENV:-"$HOME/oracle312"}
PYVER=${PYVER:-3.12}
UPSTREAM_MISAKI=${UPSTREAM_MISAKI:-/tmp/upstream-misaki}
UPSTREAM_KOKORO=${UPSTREAM_KOKORO:-/tmp/upstream-kokoro}
UV=${UV:-$(command -v uv || echo "$HOME/.local/bin/uv")}

if [ ! -x "$UV" ]; then
  echo "error: uv not found. Install it (https://docs.astral.sh/uv/) or set UV=/path/to/uv." >&2
  exit 1
fi

# --- upstream source at the pinned commits ---------------------------------------------
if [ ! -d "$UPSTREAM_MISAKI/.git" ]; then
  git clone -q https://github.com/hexgrad/misaki "$UPSTREAM_MISAKI"
fi
git -C "$UPSTREAM_MISAKI" fetch -q origin
git -C "$UPSTREAM_MISAKI" checkout -q fba1236595f2d2bf21d414ba6e57d25256afada3

if [ ! -d "$UPSTREAM_KOKORO/.git" ]; then
  git clone -q https://github.com/hexgrad/kokoro "$UPSTREAM_KOKORO"
fi
git -C "$UPSTREAM_KOKORO" fetch -q origin
git -C "$UPSTREAM_KOKORO" checkout -q dfb907a02bba8152ca444717ca5d78747ccb4bec

# --- interpreter + dependencies ---------------------------------------------------------
if [ ! -x "$VENV/bin/python" ]; then
  "$UV" venv --python "$PYVER" "$VENV"
fi

# misaki[en] brings spaCy + transformers + torch (BART fallback lives in misaki/en.py).
"$UV" pip install --python "$VENV/bin/python" "misaki[en,ja,zh,ko,vi]" vietnam_number phonikud

# espeak-ng shared library + data used by misaki/espeak.py. Already pulled in by misaki[en],
# but pin them explicitly so the harness fails loudly rather than silently degrading.
"$UV" pip install --python "$VENV/bin/python" phonemizer espeakng-loader

# --- spaCy English model (upstream: spacy.load('en_core_web_sm', enable=[tok2vec, tagger])) --
"$VENV/bin/python" - <<'PY'
import spacy

if not spacy.util.is_package("en_core_web_sm"):
    spacy.cli.download("en_core_web_sm")
print("en_core_web_sm:", spacy.util.is_package("en_core_web_sm"))
PY

# --- verify every language imports ------------------------------------------------------
"$VENV/bin/python" -W ignore - <<'PY'
import importlib

missing = []
for name in ("en", "ja", "zh", "ko", "vi", "he", "espeak"):
    try:
        importlib.import_module(f"misaki.{name}")
        print(f"  ok    misaki.{name}")
    except Exception as exc:  # noqa: BLE001
        missing.append(f"misaki.{name}: {exc}")
        print(f"  FAIL  misaki.{name}: {exc}")

if missing:
    raise SystemExit("oracle incomplete:\n" + "\n".join(missing))
print("oracle ready - all 7 misaki languages load")
PY
