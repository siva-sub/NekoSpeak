#!/usr/bin/env bash
# With paths, stage F-Droid srclibs offline; without paths, fetch the same commits for CI.
set -euo pipefail
cd "$(dirname "$0")/../.."
if (( $# == 0 )); then
  src=${FDROID_SOURCE_DIR:-"$PWD/build/fdroid/source"}
  while read -r name url revision; do
    if [[ ! -d "$src/$name/.git" ]]; then
      git init -q "$src/$name"
      git -C "$src/$name" fetch --depth=1 "$url" "$revision"
      git -C "$src/$name" checkout --detach FETCH_HEAD
    fi
  done < scripts/fdroid/sources.lock
  set -- "$src/espeak-ng" "$src/sonic" "$src/open-jtalk"
fi
[[ $# == 3 ]] || { echo "Expected espeak-ng, sonic and open-jtalk checkout paths" >&2; exit 1; }
mkdir fdroid-input  # fail rather than blend stale or untracked sources into this build
while read -r name url revision; do
  test "$(git -C "$1" rev-parse HEAD)" = "$revision"
  case "$name" in
    espeak-ng) files=(CMakeLists.txt cmake espeak-ng.pc.in "COPYING*" README.md src/CMakeLists.txt src/espeak-ng.c src/include src/libespeak-ng src/speechPlayer src/ucd-tools/{CMakeLists.txt,COPYING,COPYING.UCD,src} phsource dictsource/{en,es,fr,hi}_{rules,list,emoji} espeak-ng-data/lang/{gmw/"en*",roa/"es*",roa/"fr*",inc/hi} "espeak-ng-data/voices/!v") ;;
    sonic) files=(sonic.{c,h} LICENSE) ;;
    open-jtalk) files=(mecab-naist-jdic) ;;
    *) exit 1 ;;
  esac
  git -C "$1" archive --prefix="$name/" "$revision" -- "${files[@]}" | tar -x -C fdroid-input
  shift
done < scripts/fdroid/sources.lock
python3 scripts/fdroid/native-check-phsource.py fdroid-input/espeak-ng/phsource
