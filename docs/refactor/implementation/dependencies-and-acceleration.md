# Dependency and inference configuration audit

## Version selection

Versions below are pinned, not dynamic. For each direct library the resolver read the artifact’s official Maven metadata and compared stable numeric versions (no alpha, beta, RC or snapshots). JUnit remains on the JUnit 4 line used by Android instrumentation. The recovery snapshots are not live Gradle modules and were not edited.

| Dependency | Previous | Latest stable observed | Source |
|---|---:|---:|---|
| `com.android.tools.build:gradle` | 8.13.2 | 9.5.3 | [metadata](https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/maven-metadata.xml) |
| `androidx.core:core-ktx` | 1.12.0 | 1.19.1 | [metadata](https://dl.google.com/dl/android/maven2/androidx/core/core-ktx/maven-metadata.xml) |
| `androidx.lifecycle:lifecycle-runtime-ktx` | 2.7.0 / 2.8.2 | 2.11.1 | [metadata](https://dl.google.com/dl/android/maven2/androidx/lifecycle/lifecycle-runtime-ktx/maven-metadata.xml) |
| `androidx.appcompat:appcompat` | 1.6.1 | 1.8.0 | [metadata](https://dl.google.com/dl/android/maven2/androidx/appcompat/appcompat/maven-metadata.xml) |
| `androidx.compose:compose-bom` | 2025.08.00 | 2026.11.01 | [metadata](https://dl.google.com/dl/android/maven2/androidx/compose/compose-bom/maven-metadata.xml) |
| `androidx.navigation:navigation-compose` | 2.7.7 | 2.10.2 | [metadata](https://dl.google.com/dl/android/maven2/androidx/navigation/navigation-compose/maven-metadata.xml) |
| `com.google.android.material:material` | 1.11.0 | 1.14.0 | [metadata](https://dl.google.com/dl/android/maven2/com/google/android/material/material/maven-metadata.xml) |
| `androidx.test.ext:junit` | 1.1.5 | 1.3.0 | [metadata](https://dl.google.com/dl/android/maven2/androidx/test/ext/junit/maven-metadata.xml) |
| `androidx.test.espresso:espresso-core` | 3.5.1 | 3.7.0 | [metadata](https://dl.google.com/dl/android/maven2/androidx/test/espresso/espresso-core/maven-metadata.xml) |
| `com.google.ai.edge.litert:litert` | 2.2.0 | 2.4.1 | [metadata](https://dl.google.com/dl/android/maven2/com/google/ai/edge/litert/litert/maven-metadata.xml) |
| `org.jetbrains.kotlin:kotlin-gradle-plugin` | 2.3.21 | 2.4.21 | [metadata](https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-gradle-plugin/maven-metadata.xml) |
| `com.microsoft.onnxruntime:onnxruntime-android` | 1.18.0 | 1.32.0 | [metadata](https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/maven-metadata.xml) |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.7.3 | 1.11.0 | [metadata](https://repo.maven.apache.org/maven2/org/jetbrains/kotlinx/kotlinx-coroutines-android/maven-metadata.xml) |
| `com.google.code.gson:gson` | 2.10.1 | 2.15.0 | [metadata](https://repo.maven.apache.org/maven2/com/google/code/gson/gson/maven-metadata.xml) |
| `com.github.wendykierp:JTransforms` | 3.2 | 3.2 | [metadata](https://repo.maven.apache.org/maven2/com/github/wendykierp/JTransforms/maven-metadata.xml) |
| `junit:junit` | 4.13.2 | 4.13.2 | [metadata](https://repo.maven.apache.org/maven2/junit/junit/maven-metadata.xml) |

Gradle 9.2.0 → 9.9.3, from the [official stable release endpoint](https://services.gradle.org/versions/current); pin the [binary distribution checksum](https://services.gradle.org/distributions/gradle-9.9.3-bin.zip.sha256). The core-1.19.1 AAR declares minCompileSdk=37 and minAndroidGradlePluginVersion=9.1.0. Raising compile SDK does **not** require changing NekoSpeak’s Android 26 minimum or Android 35 target behavior. The project uses AGP’s built-in Kotlin for Android modules and the standalone Kotlin JVM plugin only for pure modules.

The Compose Android AARs additionally require **37.1 or newer** (`minCompileMinorSdk=1`); the project uses the non-preview 37.2 platform listed by the SDK repository. Native dependencies were inspected inside the actual new archives: ORT 1.32.0 ships ARM64, ARMv7, x86 and x86_64 JNI libraries; LiteRT 2.4.1 ships ARM64, ARMv7 and x86_64. This proves presence, not successful execution. The [JetBrains tested-version matrix](https://kotlinlang.org/docs/gradle-configure-project.html) is narrower than the individually latest [AGP](https://developer.android.com/build/releases/agp-9-5-0-release-notes) and [Gradle](https://docs.gradle.org/current/release-notes.html); a successful local build would not make this a vendor-certified combination. Play target changes are a separate behavioral migration and not part of a library update.

## Shipped archive checks

All three final release APKs pass `apksigner verify` and `zipalign -c -P 16 4`. Those checks do **not** fix ELF alignment inside libraries. In the ARM64 APK the ORT 1.27, LiteRT and rebuilt JNI bridges have 16 KiB `PT_LOAD` alignment, while the preserved prebuilt `libopenjtalk.so` and `libttsespeak.so` have **4 KiB**. Full 16 KiB-device native compatibility is therefore **not certified**; the remaining work is rebuilding or obtaining those two upstream binaries, rechecking ELF segments and testing on an actual 16 KiB system. Do not solve this by removing language assets or ABIs.

## What actually runs

- The shipping ONNX loader explicitly requests `ALL_OPT` and uses the configured intra-op thread count. It enables memory patterns on 64-bit and disables them on 32-bit ARM with an aligned model buffer path. Preserve that ARMv7 path until validated on actual hardware. Do not infer latency, memory use, or 16 KiB device compatibility solely from an APK containing a library.
- The experimental LiteRT graph explicitly requests `Accelerator.CPU`; adding a newer library does not enable a GPU or NPU. Experimental engines are not registered by this upgrade. JTransforms performs the Pocket denoiser FFT; updating ONNX does not accelerate this portion.
- No acceleration provider or default thread count is changed solely because the library version changed. Build/runtime capability, supported ops, full model output and voice quality must be evaluated independently.

## Acceleration decisions

| Path | Current setting | Next useful experiment |
|---|---|---|
| ORT (shipping models) | CPU EP; six threads by default for engines using the saved preference, 1–8 configurable. Shared helper defaults to four; GTCRN uses two. | First compare 1/2/4/6/8 on real arm64 hardware. For float graphs only, compare [XNNPACK](https://onnxruntime.ai/docs/execution-providers/Xnnpack-ExecutionProvider.html) with one ORT intra-op thread and spinning disabled to avoid competing pools. Profile CPU fallback; do not assume INT8 improves. |
| ORT hardware EPs | Neither NNAPI nor QNN is registered. | [NNAPI](https://onnxruntime.ai/docs/execution-providers/NNAPI-ExecutionProvider.html) is API 27+ and [deprecated](https://developer.android.com/ndk/guides/neuralnetworks/migration-guide); partition overhead may dominate short sentences. [QNN](https://onnxruntime.ai/docs/execution-providers/QNN-ExecutionProvider.html) requires a compatible build, vendor runtime and arm64 hardware. No blanket switch. |
| LiteRT | Experimental CPU/XNNPACK graphs use four threads; no weight cache. | Compare thread counts first. [GPU](https://developers.google.com/edge/litert/android/gpu) requires extra artifacts; [NPU](https://developers.google.com/edge/litert/next/npu) requires a supported vendor/device. Measure transfer and fallback costs, not just individual kernels. |
| JTransforms | GTCRN reuses a 512-point FFT. | Below the [default parallel thresholds](https://github.com/wendykierp/JTransforms/blob/master/src/main/java/org/jtransforms/utils/CommonUtils.java); do not raise global worker counts. |

Record cold load, warm p50/p95, first PCM latency, real-time factor, peak RSS, sustained thermal behavior and output parity. Keep identical audio/model/voice, device and battery/thermal conditions. Emulator functional tests are not performance measurements. See [ORT mobile guidance](https://onnxruntime.ai/docs/tutorials/mobile/) and [threading](https://onnxruntime.ai/docs/performance/tune-performance/threading.html).

ARM caveat: the historical ARMv7 loader ultimately copies into a JVM byte array; `ByteBuffer.position()` is not a native address. Do not describe it as proof of page alignment. ORT memory patterns control allocation reuse, not mmap ([API](https://onnxruntime.ai/docs/api/java/ai/onnxruntime/OrtSession.SessionOptions.html)). Native library ELF or zip alignment is a separate [16 KiB verification](https://developer.android.com/guide/practices/page-sizes); never infer physical support from emulator speech tests.

**Verification status:** All latest pins compiled into debug and test APKs after adding the now-explicit Compose icons dependency. Installing them exposed a native `SIGSEGV` in ORT 1.32.0 static initialization on the API 36 x86_64 emulator with ARM64 translation, before the first test body; do not call this release compatible based on assembly. This does not establish failure on physical ARM devices. An independent `System.load` probe in a disposable ARM64 app on the same emulator reproduced this without NekoSpeak, models, UI or preferences. Baseline 1.18.0 loaded; every stable release from 1.28.0 through 1.32.0 crashed (including 1.31.1); 1.27.0 loaded. The catalog therefore pins 1.27.0 as the newest observed load-compatible release, now verified with actual debug Kokoro, named release Piper and two-process Pocket clone speech. The full host + debug + R8 split-release build with 1.27.0 passed, with 276 host tests and no failures/errors/skips. The ARM64 debug APK embeds the 1.27.0 ELF build ID `e66542e7cab1dc1fa620f99b5f50b01746d403d4`. The broader device run caught an independent lifetime bug: two overlapping service generations shared `piper-<voice>`; releasing the stale one removed the active reader’s session. The fix gives each Piper instance its own key and tests real synthesis after the previous same-voice engine closes.
