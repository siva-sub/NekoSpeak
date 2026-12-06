# Android 当前工作树验收入口

源码基线 `7da75c4c` 加现有工作树。项目发现工具识别模块 `:app`、debug/release、包名 `com.nekospeak.tts`；未发现可安装的现成 APK。不要以先前的主机测试或仅启动模拟器替代本次应用验收。

## 设备：已实际启动，无目标包

1. `android_preflight`：Linux x64 不在该插件推荐的桌面系统范围内，首次 ADB 列表为空；SDK 位于 `/opt/android-sdk`，平台 35、构建工具 35.0.0 和 OpenJDK 21 已安装。`android_list_avds` 返回现有 `kiku-test`。没有创建、重置设备或修改主机配置。
2. `android_start_emulator(avd="kiku-test", timeoutMs=60000)` 实际返回 `started=true`、`emulator-5554`。这是模拟器，不是真机。`adb -s emulator-5554 shell getprop sys.boot_completed` 返回 `1`；`ro.build.version.sdk` 为 `36`，`ro.product.cpu.abilist` 为 `x86_64,arm64-v8a`。属性命令成功。项目[分包规则](../../../app/build.gradle.kts#L31-L37)包含 arm64-v8a；属性匹配尚不能证明原生库可加载。
3. `adb -s emulator-5554 shell pm path com.nekospeak.tts` 退出 1、无路径；`adb -s emulator-5554 shell pm list packages com.nekospeak.tts` 退出 0、无输出。没有安装或启动本项目的结果。

## 构建：先分开 Java 路径与依赖解析

[项目指定的 Java 路径](../../../gradle.properties#L6) `/opt/android-studio/jbr` 在本机不存在；`readlink -f /usr/bin/java` 返回 `/usr/lib/jvm/java-21-openjdk/bin/java`。此前[离线尝试](../behavior.md#L42-L45)仅证明默认 Java 路径无效，覆盖后本地未解析 Android 插件 8.13.2，不是在线打包结果。本次对 Google Maven 上该版本的插件标记与实现 POM 做 HTTP GET，均为 200；这不证明 Gradle 可完成所有依赖解析。

**在线实测：当前工作树指定本机 JDK 21 能否在线构建 debug APK？不能。** 游丝用 `gradle_run.py` 包装 `./gradlew -Dorg.gradle.java.home=/usr/lib/jvm/java-21-openjdk :app:assembleDebug`，用时 152.42 秒，退出 1。工作流 `a21079bda8c32d927c6353b1e5715493` 已 finish，仅清理包装器自有日志。首个失败任务 `:app:compileDebugKotlin`：[NanoEdgeEngine 的两个字段](../../../app/src/main/java/com/nekospeak/tts/engine/nanoedge/NanoEdgeEngine.kt#L18-L19)引用了当时无法解析的 `NanoEdgeFrontend`（18:27）和 `NanoEdgeGraphs`（19:25）。这是并行开发工作树的编译结果，不是旧发布版的错误；此轮没有 APK，未到安装和合成阶段。

最小解除条件：由任务 #19 的负责人确认两个声明已交付到 debug 源集，包名与引用一致；随后用相同命令重建。修复这两项仅解除已知首错，不保证没有后续编译错误。不需要为这次错误重装 SDK 或更换设备。

## 有产物后如何验收（以下未执行）

- 用 `android_install_app` 对本轮构建的 arm64 或通用 debug APK 指定当前序列号，再以 `adb -s <serial> shell pm path com.nekospeak.tts` 确认安装。安装成功不是语音合成成功。
- 构建并安装匹配的测试 APK，执行 `adb -s <serial> shell am instrument -w -e class 'com.nekospeak.tts.engine.EndToEndSynthesisTest#testPiperEngineProducesAudio' com.nekospeak.tts.test/androidx.test.runner.AndroidJUnitRunner`。[该测试](../../../app/src/androidTest/java/com/nekospeak/tts/engine/EndToEndSynthesisTest.kt#L163-L195)使用内置 Piper 对固定公开句子合成并断言音频字节数大于零。须看到实际测试通过，而非跳过；此处的回调是测试替身，不证明系统阅读器出声。
- 再从应用试听及系统阅读器分别朗读同一句，记录实际引擎、音频是否非静音、起止回调并核对朗读内容；不能将其他引擎回退或只收到完成事件当作成功。
