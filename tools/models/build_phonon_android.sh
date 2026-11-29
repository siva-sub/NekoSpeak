#!/usr/bin/env bash
# Build from the pinned Gradium source; no weights, accounts or private tokens required.
set -euo pipefail
root=$(git rev-parse --show-toplevel)
src="$root/.cache/model-integration/phonon-build-ece09255"
mkdir -p "$src"
rev=ece09255bee59e877e42ee50884a38ece8867738
curl -fsSL "https://codeload.github.com/gradium-ai/xn-ptts/tar.gz/$rev" | tar xz --strip-components=1 -C "$src"
bin="${ANDROID_NDK_HOME:?use Android NDK r28c}/toolchains/llvm/prebuilt/linux-x86_64/bin"
export CC_aarch64_linux_android="$bin/aarch64-linux-android26-clang" CXX_aarch64_linux_android="$bin/aarch64-linux-android26-clang++" AR_aarch64_linux_android="$bin/llvm-ar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC_aarch64_linux_android"
export RUSTFLAGS="-C target-cpu=generic -C strip=symbols -C link-arg=-Wl,-z,max-page-size=16384"
rustup target add aarch64-linux-android
cargo build --locked --manifest-path "$src/Cargo.toml" --target aarch64-linux-android --release -p ptts-ffi
out="$root/app/src/main/jniLibs/arm64-v8a"
install -m 644 "$src/target/aarch64-linux-android/release/libptts_ffi.so" "$out/libptts_ffi.so"
"$CC_aarch64_linux_android" -O2 -shared -fPIC -Wl,-z,max-page-size=16384 -Wl,-soname,libphonon_jni.so -I"$src/ptts-ffi/include" "$root/tools/models/phonon_jni.c" -L"$out" -lptts_ffi -o "$out/libphonon_jni.so"
sha256sum "$out"/lib{phonon_jni,ptts_ffi}.so
