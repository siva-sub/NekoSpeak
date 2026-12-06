#!/usr/bin/env bash
# Offline: archive selected sources from the gitlinks initialized by F-Droid or CI.
set -euo pipefail
cd "$(dirname "$0")/../.."
mkdir fdroid-input  # fail rather than blend stale or untracked sources into this build
for name in espeak-ng sonic open-jtalk; do
  checkout="fdroid-upstream/$name"
  revision=$(git rev-parse ":$checkout")  # pinned gitlink, never a branch or tag
  if [[ ! -e "$checkout/.git" || $(git -C "$checkout" rev-parse HEAD) != "$revision" ]]; then
    echo "Expected initialized submodule $checkout at $revision; use git submodule update --init" >&2
    exit 1
  fi
  case "$name" in
    espeak-ng) files=(CMakeLists.txt cmake espeak-ng.pc.in "COPYING*" README.md src/CMakeLists.txt src/espeak-ng.c src/include src/libespeak-ng src/speechPlayer src/ucd-tools/{CMakeLists.txt,COPYING,COPYING.UCD,src} phsource dictsource/{en,es,fr,hi}_{rules,list,emoji} espeak-ng-data/lang/{gmw/"en*",roa/"es*",roa/"fr*",inc/hi} "espeak-ng-data/voices/!v") ;;
    sonic) files=(sonic.{c,h} LICENSE) ;;
    open-jtalk) files=(mecab-naist-jdic) ;;
  esac
  git -C "$checkout" archive --prefix="$name/" "$revision" -- "${files[@]}" | tar -x -C fdroid-input
done
python3 scripts/fdroid/native-check-phsource.py fdroid-input/espeak-ng/phsource
