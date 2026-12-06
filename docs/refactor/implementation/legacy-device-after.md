# 旧引擎设备复验：17 组路由通过，Piper 产生音频字节

2026-11-28 04:02（UTC+8），API 36 模拟器 `emulator-5554`。沿用 #26 安装的 `com.nekospeak.tts.dev` 1.5.0（17），未重新安装主应用。其代码基线是 `7da75c4c` 加 #26 构建时的工作树，不是干净提交。设备 `base.apk` 在测试前后的 SHA-256 都是 `1bce28c1d7f389010f9c427e4f9838d193d7f2e213087110e1f08477d69bf9a3`，与 #26 的 arm64-v8a 调试包逐字一致。

**复跑。** 影踪单独构建 `:app:assembleDebugAndroidTest`，工作流 `a91d10355091682a85a58c0442010cce` 退出 0。测试包摘要为 `48639dae467ace7a38933f4ab8a301e657e518fa69d79f9db1e06abb123f4d03`，目标包名确实含 `.dev`。执行：

```sh
p=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
sha256sum "$p"
/opt/android-sdk/build-tools/35.0.0/aapt dump xmltree "$p" AndroidManifest.xml
adb -s emulator-5554 install -r "$p"
adb -s emulator-5554 shell pm list instrumentation com.nekospeak.tts.dev
adb -s emulator-5554 shell am instrument -w -r -e class com.nekospeak.tts.engine.LegacyRoutingDeviceTest,com.nekospeak.tts.engine.EndToEndSynthesisTest com.nekospeak.tts.dev.test/androidx.test.runner.AndroidJUnitRunner
```

安装返回 `Success`；JUnit `OK (6 tests)`，16.152 秒，0 个失败、0 个跳过。6 是测试方法数，不是路由数。

| 实际执行 | 结果与边界 |
|---|---|
| [路由设备测试](../../../app/src/androidTest/java/com/nekospeak/tts/engine/LegacyRoutingDeviceTest.kt#L19-L54)：一个方法循环 17 组 | 全部通过。逐项通过的名称：`unset`、`stored-kokoro`、`pocket`、`explicit-piper`、`removed`、`explicit-unknown`、`stored-unknown`、`explicit-kitten`、`bare-piper`、`piperX`、`supertonic`、`moss`、`alias-misaki`、`alias-bart`、`alias-espeak`、`alias-espeak-ng`、`alias-libtashkeel`。使用真实工厂、实际引擎类型及隔离的偏好文件，检查构造前模型、构造后原始键值、音色兼容性及用例指定的 Piper 音色。已从测试 APK 解包核对 [17 个输入和逐项预期](../../../app/src/androidTest/assets/engine_vectors/legacy.json) 与工作树一致，SHA-256 `2997399ec0869aff63d6552c051b7d8ad401fad07b80612e7455f0e2cba7fb59`。 |
| [输出管线](../../../app/src/androidTest/java/com/nekospeak/tts/engine/EndToEndSynthesisTest.kt#L46-L156)：四个方法 | 空采样、分块上限、取消后拒收、正弦输入转换为单声道 16 位 PCM 均通过。使用模拟回调和人工采样，不是系统回调或模型输出。 |
| [真实 Piper](../../../app/src/androidTest/java/com/nekospeak/tts/engine/EndToEndSynthesisTest.kt#L162-L195)：一个方法 | 实际初始化随包 `en_US-amy-low`，输入 `Hello, this is a test of the NekoSpeak text to speech engine.`，`en-us`、速度 1.0，验证采样率大于零、回调收到音频字节。测试未报告确切采样数、振幅或听感，不能宣称已听辨正确。 |

**与改前区分。** [改前记录](before.md)已验证的是主机构造分支及模拟回调；17 项中覆盖相应 7 个分支，改后设备结果未与那些预期冲突。没有旧版设备音频或同一设备上的旧服务回调记录，故**没有项目能据此判为设备前后等价**。改前预定 `The left door is open.` 的 Kokoro/af_heart 和 Piper/lessac 配对没有此次设备实测；APK 仅检出 amy-low 的 Piper 权重，没有以替代音色冒充固定输入。第三方阅读器、真实系统回调顺序、默认引擎切换及主观音质均未测。

**交还设备。** 测试前应用无 `shared_prefs`，测试后该目录内无偏好文件；路由测试自建的测试偏好在 `finally` 清除。`adb shell settings get secure tts_default_synth` 前后均为 `null`，没有需要恢复的用户选择。已直接通知 #31 接手；保留测试入口，未清空应用数据或替换主包。
