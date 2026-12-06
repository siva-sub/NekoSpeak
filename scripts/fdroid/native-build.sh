#!/usr/bin/env bash
# Build the two phonemizer libraries from the prepared source tree.
set -euo pipefail
cd "$(dirname "$0")/../.."
src="$PWD/fdroid-input"
ndk=${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to Android NDK r28c}
bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
out=build/fdroid/jniLibs/arm64-v8a; mkdir -p "$(dirname "$out")"; mkdir "$out"
jobs=${JOBS:-4}
# NDK CMake ignores environment CFLAGS. Normalize __FILE__ and the inputs to ELF build IDs.
maps="-g0 '-ffile-prefix-map=$PWD=.' '-ffile-prefix-map=$ndk=/ndk'"
args=(-G Ninja -DCMAKE_BUILD_TYPE=Release "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_STL=c++_static)
args+=("-DCMAKE_C_FLAGS=$maps" "-DCMAKE_CXX_FLAGS=$maps")
cmake -S scripts/fdroid/espeak -B build/fdroid/check-espeak "${args[@]}" -DANDROID_PLATFORM=android-26 -DESPEAK_SOURCE="$src/espeak-ng" -DSONIC_SOURCE="$src/sonic"
cmake --build build/fdroid/check-espeak --target espeak-ng -j "$jobs"
"$bin/llvm-strip" --strip-unneeded build/fdroid/check-espeak/out/libttsespeak.so -o "$out/libttsespeak.so"
cmake -S app/src/main/cpp/open_jtalk -B build/fdroid/check-jtalk "${args[@]}" -DANDROID_PLATFORM=android-26
cmake --build build/fdroid/check-jtalk --target openjtalk -j "$jobs"
"$bin/llvm-strip" --strip-unneeded build/fdroid/check-jtalk/libopenjtalk.so -o "$out/libopenjtalk.so"
sha256sum "$out"/*.so
