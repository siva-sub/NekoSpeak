# Open JTalk Native Library

✓ **Completed** - Pre-compiled libraries are present and ready for use.

## Installed Files

| File | ABI | Size | Build |
|------|-----|------|-------|
| `arm64-v8a/libopenjtalk.so` | ARM64 devices | 8.6 MB | NDK r27, Android API 21+ |
| `x86_64/libopenjtalk.so` | x86_64 devices (emulator) | 8.1 MB | NDK r27, Android API 21+ |

## Build Details

**Source:** r9y9/open_jtalk v1.11.2 (fork with CMake support)  
**Built with:** Android NDK r27 (12077973)  
**Platform:** Android API 21+  
**Build type:** Release with debug info  
**Date:** 2026-03-09

## Verification

```bash
# Verify ELF format
file app/src/main/jniLibs/arm64-v8a/libopenjtalk.so
# Output: ELF 64-bit LSB shared object, ARM aarch64, version 1 (SYSV), dynamically linked, for Android 21

file app/src/main/jniLibs/x86_64/libopenjtalk.so
# Output: ELF 64-bit LSB shared object, x86-64, version 1 (SYSV), dynamically linked, for Android 21
```

## Rebuilding (If Needed)

Helper script available at `scripts/build_openjtalk_android.sh`:

```bash
# Requirements: Android NDK r21+
export ANDROID_NDK_HOME=/path/to/android-ndk
./scripts/build_openjtalk_android.sh
```

## Integration

- **JNI wrapper:** `app/src/main/cpp/openjtalk_wrapper.c`
- **CMake configuration:** `app/src/main/cpp/CMakeLists.txt` (IMPORTED library)
- **Kotlin wrapper:** `app/src/main/java/com/nekospeak/tts/engine/OpenJtalkWrapper.kt`

The library is loaded automatically via `System.loadLibrary("openjtalk")` in `OpenJtalkWrapper.kt`.