#!/usr/bin/env bash
set -euo pipefail
root=$(git rev-parse --show-toplevel)
src=${FDROID_SOURCE_DIR:-"$root/build/fdroid/source"}
mkdir -p "$src"
while read -r name repo revision; do
  if [[ ! -d "$src/$name/.git" ]]; then
    git init -q "$src/$name"
    git -C "$src/$name" fetch --depth=1 "https://github.com/$repo.git" "$revision"
    git -C "$src/$name" checkout --detach FETCH_HEAD
  fi
  test "$(git -C "$src/$name" rev-parse HEAD)" = "$revision"
done < "$root/scripts/fdroid/sources.lock"
archive="$src/open-jtalk_1.11.orig.tar.gz"
if [[ ! -f "$archive" ]]; then
  curl -fL --retry 2 https://deb.debian.org/debian/pool/main/o/open-jtalk/open-jtalk_1.11.orig.tar.gz -o "$archive"
fi
printf '%s  %s\n' 20fdc6aeb6c757866034abc175820573db43e4284707c866fcd02c8ec18de71f "$archive" | sha256sum -c -
cargo fetch --locked --manifest-path "$src/phonon/Cargo.toml" --target aarch64-linux-android
