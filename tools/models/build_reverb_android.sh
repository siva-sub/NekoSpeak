#!/usr/bin/env bash
# Build the signed APK input (weights are never bundled). Run from the repository root.
set -euo pipefail
root=$(pwd -P); test -f "$root/app/build.gradle.kts"
ndk=${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to Android NDK r28c (28.2.13676358)}
work=$(mktemp -d "${TMPDIR:-/tmp}/reverb-build.XXXXXXXX"); pin=bb8c03348d2a01cee1ff0bedc6e51f10a3c658d4
git init -q "$work/src"
git -C "$work/src" fetch --depth=1 https://github.com/JRufer/audio.cpp "$pin"
git -C "$work/src" checkout --detach "$pin"
cmake -S "$work/src" -B "$work/build" -G Ninja -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static \
  -DAUDIOCPP_MODEL_SET=custom -DAUDIOCPP_MODELS=reverb -DAUDIOCPP_DEPLOYMENT_BUILD=ON -DAUDIOCPP_BUILD_NATIVE_MODEL_MANAGER=OFF \
  -DENGINE_ENABLE_OPENMP=OFF -DGGML_OPENMP=OFF -DENGINE_ENABLE_NATIVE_CPU=OFF -DGGML_NATIVE=OFF -DBUILD_SHARED_LIBS=OFF -DENGINE_ENABLE_CUDA=OFF -DENGINE_ENABLE_VULKAN=OFF
cmake --build "$work/build" --target audiocpp_cli -j "${JOBS:-4}"
"$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-all "$work/build/bin/audiocpp_cli" -o "$root/app/src/main/jniLibs/arm64-v8a/libreverb_render.so"
echo "Build directory retained at $work"
