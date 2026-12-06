#!/usr/bin/env bash
# Dictionary compilers run on the host; all native and data inputs are local.
set -euo pipefail
cd "$(dirname "$0")/../.."
src="$PWD/fdroid-input"
assets="$PWD/build/fdroid/assets"
host="$PWD/build/fdroid/host-espeak-ng"
cmake -S "$src/espeak-ng" -B "$host" -G Ninja -DCMAKE_BUILD_TYPE=Release -DFETCHCONTENT_SOURCE_DIR_SONIC-GIT="$src/sonic" -DFETCHCONTENT_FULLY_DISCONNECTED=ON -DUSE_MBROLA=OFF -DUSE_LIBPCAUDIO=OFF -DENABLE_TESTS=OFF -DBUILD_SHARED_LIBS=OFF
cmake --build "$host" --target espeak-ng-data/{en,es,fr,hi}_dict -j "${JOBS:-4}"
mkdir -p "$assets"; mkdir "$assets/espeak-ng-data"
cp -R "$host/espeak-ng-data/"{en_dict,es_dict,fr_dict,hi_dict,intonations,phondata,phonindex,phontab,lang} "$assets/espeak-ng-data/"
OPENJTALK_DICT_SOURCE="$src/open-jtalk/mecab-naist-jdic" OPENJTALK_DICT_OUT="$assets/open_jtalk_dic" bash scripts/g2p/gen_ja_openjtalk_dict.sh

licenses="$assets/licenses"
mkdir -p "$licenses/"{espeak-ng,sonic,open_jtalk}
cp "$src/espeak-ng/"COPYING* "$src/espeak-ng/README.md" "$licenses/espeak-ng/"
cp "$src/sonic/LICENSE" "$licenses/sonic/"
printf '%s\n' 'Sonic Library — Copyright 2010 Bill Cox. Apache License, Version 2.0.' > "$licenses/sonic/NOTICE"
jtalk=app/src/main/cpp/open_jtalk/src
cp "$jtalk/COPYING" "$licenses/open_jtalk/engine.txt"
cp "$jtalk/mecab/COPYING" "$licenses/open_jtalk/mecab.txt"
cp "$jtalk/mecab-naist-jdic/COPYING" "$licenses/open_jtalk/vendored-dictionary.txt"
cp "$src/open-jtalk/mecab-naist-jdic/COPYING" "$licenses/open_jtalk/dictionary-1.11.txt"
