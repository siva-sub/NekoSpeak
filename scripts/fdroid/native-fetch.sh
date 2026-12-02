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
cargo fetch --locked --manifest-path "$src/phonon/Cargo.toml" --target aarch64-linux-android
