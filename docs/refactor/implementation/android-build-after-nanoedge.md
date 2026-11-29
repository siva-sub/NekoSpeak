# nano-edge 交接后的整包复验

**结果：debug APK 构建、安装和 Android 系统 TTS 服务发现均通过；未执行语音合成。** 本次只检验交接的开发工作树，不是发布包，也不是 ARM 真机测试。

## 构建输入和结果

`git rev-parse HEAD`：`7da75c4c59460899bfca935feb4dd36d20c7d239`。构建交接时 `git status --porcelain | wc -l` 为 66 行（包括按目录折叠的未跟踪项，不代表 66 个文件）；工厂有并行修改，nano-edge 源码目录未跟踪。入口[第 18–19 行](../../../app/src/main/java/com/nekospeak/tts/engine/nanoedge/NanoEdgeEngine.kt#L18-L19)改为引用同包的 [NanoEdgeEnglishInput](../../../app/src/main/java/com/nekospeak/tts/engine/nanoedge/NanoEdgeEnglishInput.kt#L13) 和 [NanoEdgeCpuPipeline](../../../app/src/main/java/com/nekospeak/tts/engine/nanoedge/NanoEdgeCpuPipeline.kt#L13)。不需要上次未解析的两个旧类名。

| 构建交接文件 | SHA-256 |
|---|---|
| NanoEdgeEngine.kt | `80aa0e4863126db7c6d113c3c36a8d4c440e3b56f3b5bb09a1017a110f759972` |
| NanoEdgeEnglishInput.kt | `d3782c8357baacda3affffbc127ce4c9af8ed594407445a5d0bc3edc3d5a0937` |
| NanoEdgeCpuPipeline.kt | `568734f67d79bbd1a49832cf7221f993353ddda38496fc377eed5186792866d5` |

任务 #26 讨论第 9 条记录了游丝的独立执行结果。问题「补齐 nano-edge 实现后能否构建 debug APK？」答案是能。Gradle 记录包装器执行 `./gradlew -Dorg.gradle.java.home=/usr/lib/jvm/java-21-openjdk :app:assembleDebug` 一次，82.55 秒，退出 0；工作流 `aba49411edb55a6fae4e79987d3f219b` 已 finish，仅清理包装器自有日志。产物位于 `app/build/outputs/apk/debug/`：`app-universal-debug.apk`、`app-arm64-v8a-debug.apk`、`app-armeabi-v7a-debug.apk`。

## 安装与服务发现

- 在 API 36 模拟器 `emulator-5554` 上，`ro.product.cpu.abilist` 为 `x86_64,arm64-v8a`。选择本次 `app-arm64-v8a-debug.apk`，SHA-256 `1bce28c1d7f389010f9c427e4f9838d193d7f2e213087110e1f08477d69bf9a3`。`aapt dump badging` 识别的包名是 **`com.nekospeak.tts.dev`**，不是无 `.dev` 后缀的包名。
- `android_install_app(serial="emulator-5554", apkPath="app/build/outputs/apk/debug/app-arm64-v8a-debug.apk")` 返回 `installed=true` 和 `Success`。再运行下列三项确认。命令整体退出 0。

```sh
adb -s emulator-5554 shell pm path com.nekospeak.tts.dev
adb -s emulator-5554 shell dumpsys package com.nekospeak.tts.dev
adb -s emulator-5554 shell cmd package query-services --brief -a android.intent.action.TTS_SERVICE -p com.nekospeak.tts.dev
```

第一项返回设备上的 `base.apk`；第二项返回 `versionCode=17`、`versionName=1.5.0`，与 APK 自报版本一致；第三项返回 `1 services found`，唯一入口是 `com.nekospeak.tts.dev/com.nekospeak.tts.NekoTtsService`。这些证据证明 Android 能发现该安装包的服务，**不证明它是系统默认引擎，也不证明引擎能出声**。本轮未构建测试 APK、未发合成请求、未观测 PCM 或听感。后续设备测试须指向带 `.dev` 后缀的实际安装包。
