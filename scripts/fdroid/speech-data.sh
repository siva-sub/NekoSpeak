#!/usr/bin/env bash
# Rebuild the portable dictionaries with host tools, not the Android cross-compiler.
set -euo pipefail
root=$(git rev-parse --show-toplevel); cd "$root"
src=${FDROID_SOURCE_DIR:-"$root/build/fdroid/source"}
assets="$root/build/fdroid/assets"
host="$root/build/fdroid/host-espeak-ng"
cmake -S "$src/espeak-ng" -B "$host" -G Ninja -DCMAKE_BUILD_TYPE=Release -DFETCHCONTENT_SOURCE_DIR_SONIC-GIT="$src/sonic" -DFETCHCONTENT_FULLY_DISCONNECTED=ON -DUSE_MBROLA=OFF -DUSE_LIBPCAUDIO=OFF -DBUILD_SHARED_LIBS=OFF
cmake --build "$host" --target data -j 1
mkdir -p "$assets/espeak-ng-data"
cp -R "$host/espeak-ng-data/." "$assets/espeak-ng-data/"
archive="$src/open-jtalk_1.11.orig.tar.gz"
printf '%s  %s\n' 20fdc6aeb6c757866034abc175820573db43e4284707c866fcd02c8ec18de71f "$archive" | sha256sum -c -
dictionary=$(mktemp -d "$root/build/fdroid/jdic.XXXXXXXX")
tar -xzf "$archive" --strip-components=1 -C "$dictionary" open_jtalk-1.11/mecab-naist-jdic
OPENJTALK_DICT_SOURCE="$dictionary/mecab-naist-jdic" OPENJTALK_DICT_OUT="$assets/open_jtalk_dic" bash scripts/g2p/gen_ja_openjtalk_dict.sh
