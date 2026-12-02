#!/usr/bin/env bash
# Compile ARM64 native inputs. Run native-fetch.sh first; no model weights or signing keys are used.
set -euo pipefail
root=$(git rev-parse --show-toplevel); cd "$root"
src=${FDROID_SOURCE_DIR:-"$root/build/fdroid/source"}
while read -r name repo revision; do
  test "$(git -C "$src/$name" rev-parse HEAD)" = "$revision"
  git -C "$src/$name" diff --quiet HEAD --
done < scripts/fdroid/sources.lock
ndk=${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to Android NDK r28c}
bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
out=build/fdroid/jniLibs/arm64-v8a; mkdir -p "$out"
jobs=${JOBS:-4}
args=(-G Ninja -DCMAKE_BUILD_TYPE=Release "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_STL=c++_static)
cmake -S scripts/fdroid/espeak -B build/fdroid/check-espeak "${args[@]}" -DANDROID_PLATFORM=android-26 -DESPEAK_SOURCE="$src/espeak-ng" -DSONIC_SOURCE="$src/sonic"
cmake --build build/fdroid/check-espeak --target espeak-ng -j "$jobs"
"$bin/llvm-strip" --strip-unneeded build/fdroid/check-espeak/out/libttsespeak.so -o "$out/libttsespeak.so"
cmake -S app/src/main/cpp/open_jtalk -B build/fdroid/check-jtalk "${args[@]}" -DANDROID_PLATFORM=android-26
cmake --build build/fdroid/check-jtalk --target openjtalk -j "$jobs"
"$bin/llvm-strip" --strip-unneeded build/fdroid/check-jtalk/libopenjtalk.so -o "$out/libopenjtalk.so"
export CC_aarch64_linux_android=$bin/aarch64-linux-android26-clang CXX_aarch64_linux_android=$bin/aarch64-linux-android26-clang++ AR_aarch64_linux_android=$bin/llvm-ar
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=$CC_aarch64_linux_android
export RUSTFLAGS="-C target-cpu=generic -C strip=symbols -C link-arg=-Wl,-z,max-page-size=16384"
cargo build --offline --locked --manifest-path "$src/phonon/Cargo.toml" --target aarch64-linux-android --release -p ptts-ffi -j "$jobs"
install -m 644 "${CARGO_TARGET_DIR:-$src/phonon/target}/aarch64-linux-android/release/libptts_ffi.so" "$out/libptts_ffi.so"
"$CC_aarch64_linux_android" -O2 -shared -fPIC -Wl,-z,max-page-size=16384 -Wl,-soname,libphonon_jni.so -I"$src/phonon/ptts-ffi/include" tools/models/phonon_jni.c -L"$out" -lptts_ffi -o "$out/libphonon_jni.so"
cmake -S "$src/reverb" -B build/fdroid/check-reverb "${args[@]}" -DANDROID_PLATFORM=android-28 -DFETCHCONTENT_FULLY_DISCONNECTED=ON -DAUDIOCPP_MODEL_SET=custom -DAUDIOCPP_MODELS=reverb -DAUDIOCPP_DEPLOYMENT_BUILD=ON -DAUDIOCPP_BUILD_NATIVE_MODEL_MANAGER=OFF -DENGINE_ENABLE_OPENMP=OFF -DGGML_OPENMP=OFF -DENGINE_ENABLE_NATIVE_CPU=OFF -DGGML_NATIVE=OFF -DBUILD_SHARED_LIBS=OFF -DENGINE_ENABLE_CUDA=OFF -DENGINE_ENABLE_VULKAN=OFF
cmake --build build/fdroid/check-reverb --target audiocpp_cli -j "$jobs"
"$bin/llvm-strip" --strip-all build/fdroid/check-reverb/bin/audiocpp_cli -o "$out/libreverb_render.so"
sha256sum "$out"/*.so
