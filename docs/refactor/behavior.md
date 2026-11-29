# 合成行为：哪些结果可以在主机上复现

基线为本地 HEAD `7da75c4c59460899bfca935feb4dd36d20c7d239` 加当时的工作树，不是上游 main。以下命令均在仓库根目录执行，不改产品实现。Kokoro 的两个生产文件与测试文件没有本地修改。Matcha 参考脚本未纳入 HEAD，`git hash-object tools/models/verify_matcha.py` 为 `713ee2953a7a35ce2b433cee4c1dd8a6917d29f8`；不能把它的结果当作该提交的 Android 行为。

## 生产代码：Kokoro 模型前的输入处理

在 Bash 中使用本机缓存的 Kotlin 编译器和 JUnit，直接编译被测源码；不依赖 Android 插件、设备或模型。

```bash
set -e
libs=("$HOME"/.gradle/wrapper/dists/gradle-8.11.1-bin/*/*/lib); lib=${libs[0]}
cp="$lib/kotlin-stdlib-2.0.20.jar:$lib/junit-4.13.2.jar:$lib/hamcrest-core-1.3.jar"
out=$(mktemp -d); p=com/nekospeak/tts/engine/kokoro
java -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -classpath "$cp" -d "$out" app/src/main/java/$p/Kokoro{Vocab,Pipeline}.kt app/src/test/java/$p/KokoroPipelineTest.kt
java -cp "$out:$cp" org.junit.runner.JUnitCore com.nekospeak.tts.engine.kokoro.KokoroPipelineTest
```

实测 `OK (9 tests)`，退出 0。正常输入 `hd` 预期编码为 `[0,50,46,0]`；含无法编码字符的 `hZZ` 预期保留 1 个编号，音色行仍按原始长度取第 2 行（从 0 开始）；空音素长度、510 个音色向量时预期下标为 0 而非抛异常。这三项断言均通过，见 [KokoroPipelineTest:25–42](../../engines/src/test/java/com/nekospeak/tts/engine/kokoro/KokoroPipelineTest.kt#L25-L42) 和 [同一测试:99–102](../../engines/src/test/java/com/nekospeak/tts/engine/kokoro/KokoroPipelineTest.kt#L99-L102)。这不是服务接受空文本的证明。

## 参考模型：固定英文句子的音频及失败输入

使用仓库本地模型缓存和已有 Python 虚拟环境。三个命令分别执行；后两条预期失败。

```bash
d=$(mktemp -d); .cache/model-integration/venv/bin/python tools/models/verify_matcha.py --output "$d/out.wav"
PYTHONDONTWRITEBYTECODE=1 .cache/model-integration/venv/bin/python -c 'from pathlib import Path; from tools.models import verify_matcha as m; m.TEXT="zzzzqnonword"; m.reference(Path(".cache/model-integration/weights/matcha_litert"))'
d=$(mktemp -d); .cache/model-integration/venv/bin/python tools/models/verify_matcha.py --directory "$d" --output "$d/out.wav"
```

| 输入 | 预期 | 实测 | 退出码 |
|---|---|---|---:|
| `Hello world. This is a speech test.`，本地 Matcha 模型，种子 42 | 生成有限、非静音的单声道音频 | 39 个音素、276 帧、70,656 个采样、22,050 Hz，均方根振幅 0.05268104092330795 | 0 |
| 同一模型，改为词典外文本 `zzzzqnonword` | 固定句子参考入口直接查词，不能处理该词 | 第 66 行 `KeyError: 'zzzzqnonword'` | 1 |
| 固定句子，模型目录为空 | 读取模型配置失败 | 第 60 行 `FileNotFoundError`，找不到 `config.json` | 1 |

以上两条失败都来自[主机参考入口:59–75](../../tools/models/verify_matcha.py#L59-L75)，不是 Android 引擎缺陷。

## 没有验证的部分

`adb devices -l` 只返回表头，没有已连接设备。本次没有观察 Android 服务回调、设备上的模型加载失败、取消时刻或最终播放音质。待有设备及对应权重后再记录实际错误回调、终止顺序和 PCM（原始音频采样）长度。本次未确认需要修复的产品缺陷。

Gradle 验证使用 `python3 .agents/skills/gradle-run/scripts/gradle_run.py` 的 `create`、`run --workflow <id> --scope targeted --question '<问题>' -- <命令>`、`finish --workflow <id>`。工作记录 `53c3e94cae302f874a48678bfdd99136` 已结束，清理范围仅为包装器自己的日志。

1. “当前合成请求适配和 Kokoro 音素边界用例是否通过？”执行 `./gradlew :app:testDebugUnitTest --tests '*TtsEngineV2ContractTest' --tests '*KokoroPipelineTest'`，退出 1：配置指定的 `/opt/android-studio/jbr` 无效，没有运行测试。
2. “覆盖不存在的 Java 路径后，两类基线测试是否通过？”同一命令在 `./gradlew` 后加 `-Dorg.gradle.java.home=/usr/lib/jvm/java-21-openjdk --offline`，退出 1：离线找不到 `com.android.application:8.13.2` 插件。上面的直接 JUnit 运行仅补验 Kokoro 的 9 项，不声称已通过请求适配或全量构建。
