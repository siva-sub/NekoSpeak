#!/usr/bin/env bash
#
# Regenerate the Open J Talk dictionary assets from the full Open JTalk 1.11 source distribution.
#
# WHY THIS EXISTS
# ---------------
# app/src/main/assets/open_jtalk_dic/{sys.dic,matrix.bin,char.bin,unk.dic} is the dictionary the
# JNI frontend (app/src/main/cpp/openjtalk_wrapper.c) loads. It MUST be compiled from Open J Talk's
# own NAIST-JDIC source, whose rows carry the accent / mora / chain-rule columns:
#
#   世界,<left>,<right>,<cost>,名詞,一般,*,*,*,*,世界,セカイ,セカイ,1/3,C1
#                                          ^orig  ^read ^pron  ^acc ^chain
#
# An earlier revision of these assets was compiled from a plain MeCab NAIST-JDIC (feature string
# `世界,名詞,一般,*,*,*,*,世界,セカイ,セカイ,,` - no accent/chain). Open J Talk's NJD passes
# (njd_set_pronunciation / njd_set_accent_* / njd_set_long_vowel) need those columns: without them
# every kanji node degrades to read=pron="、" pos=記号, i.e. the dictionary cannot read kanji at all.
#
# The full upstream dictionary source (including unidic-csj.csv) must be available at:
#   app/src/main/assets/open_jtalk-1.11/mecab-naist-jdic/ (or set OPENJTALK_DICT_SOURCE)
#     naist-jdic.csv   (54 MB, the vocabulary rows)
#     matrix.def       (connection matrix)
#     char.def, unk.def
#
# The tool is built from the vendored MeCab in app/src/main/cpp/open_jtalk/ (CMakeLists.host.txt).
#
# USAGE
# -----
#   scripts/g2p/gen_ja_openjtalk_dict.sh
#
# Reproducibility check (see PROVENANCE in app/src/main/assets/open_jtalk_dic/README.md):
# matrix.bin / char.bin / unk.dic are byte-identical to pyopenjtalk 0.4.1's canonical
# open_jtalk_dic_utf_8-1.11. sys.dic is the same size with an equivalent (probe-verified) content.
#
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
OJ_DIR="$REPO_ROOT/app/src/main/cpp/open_jtalk"
SRC_DIR="${OPENJTALK_DICT_SOURCE:-$REPO_ROOT/app/src/main/assets/open_jtalk-1.11/mecab-naist-jdic}"
OUT_DIR="${OPENJTALK_DICT_OUT:-$REPO_ROOT/app/src/main/assets/open_jtalk_dic}"
WORK="${REPO_ROOT}/build/openjtalk-dict"

command -v cmake >/dev/null || { echo "error: cmake not found" >&2; exit 1; }
command -v g++ >/dev/null || { echo "error: g++ not found" >&2; exit 1; }
[ -f "$SRC_DIR/unidic-csj.csv" ] && [ -f "$SRC_DIR/naist-jdic.csv" ] || { echo "error: source CSV missing: $SRC_DIR/naist-jdic.csv" >&2; exit 1; }

echo "==> building host mecab-dict-index from $OJ_DIR (CMakeLists.host.txt)"
mkdir -p "$WORK/index-src"
ln -sfn "$OJ_DIR/CMakeLists.host.txt" "$WORK/index-src/CMakeLists.txt"
ln -sfn "$OJ_DIR/src" "$WORK/index-src/src"
cmake -S "$WORK/index-src" -B "$WORK/index-build" -DCMAKE_BUILD_TYPE=Release >/dev/null
cmake --build "$WORK/index-build" -j"${JOBS:-4}" >/dev/null
INDEX="$WORK/index-build/mecab-dict-index"
[ -x "$INDEX" ] || { echo "error: mecab-dict-index not built" >&2; exit 1; }

echo "==> compiling NAIST-JDIC (this reads 54 MB of CSV and writes a ~103 MB sys.dic)"
dic_src=$(mktemp -d "$WORK/dic-src.XXXXXXXX")
cp -r "$SRC_DIR/." "$dic_src/"
cd "$dic_src"
cp _left-id.def left-id.def
cp _rewrite.def rewrite.def
cp _pos-id.def pos-id.def
cp _right-id.def right-id.def
# No explicit input file: mecab-dict-index compiles the dictionary described by -d (naist-jdic.csv
# + matrix.def + char.def + unk.def). -t UTF-8 matches the vendored MeCab (MECAB_UTF8_USE_ONLY).
"$INDEX" -d . -o . -f UTF-8 -t UTF-8 naist-jdic.csv

echo "==> installing into $OUT_DIR"
mkdir -p "$OUT_DIR"
for f in sys.dic matrix.bin char.bin unk.dic; do
  [ -f "$dic_src/$f" ] || { echo "error: $f was not produced" >&2; exit 1; }
  cp "$dic_src/$f" "$OUT_DIR/$f"
done

echo "==> integrity (sha256  size  file)"
( cd "$OUT_DIR" && sha256sum sys.dic matrix.bin char.bin unk.dic && stat -c '%s  %n' sys.dic matrix.bin char.bin unk.dic )
echo "==> done"
