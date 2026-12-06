# 新引擎应接在哪里

依据：任务 #1 已验收的本地工作树（HEAD `7da75c4`，含未提交内容）。以下是源码调用关系，不是已发布版本或真机合成结果。建议保留已有的请求、音频输出和生命周期接口；优先归拢分散的模型选择规则，不把推理过程抽成共同父类。

## 共享职责与改动面

|调用方向与依据|新增引擎时谁需要改，谁不必改|
|---|---|
|系统服务 → 引擎 → 音频接收方。[服务](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt#L673-L727)从实例取采样率，再传入请求和输出管线；[引擎接口](../../core/src/main/kotlin/com/nekospeak/tts/engine/TtsEngine.kt#L5-L58)接收文本、音色、语速、语言、取消标志，返回浮点采样块。[管线](../../service/src/main/java/com/nekospeak/tts/engine/SynthesisCallbackPipeline.kt#L110)把字节交给 Android。|新实现接入 `synthesize`，不直接操作 Android 回调。若输出可适配现有音频格式，服务的通用合成路径不必新增类型分支。试听端只将所选音色放入参数，再调用 Android 的 `speak`，不是另一个引擎工厂：[试听调用](../../service/src/main/java/com/nekospeak/tts/audio/NekoTtsPreviewSpeaker.kt#L77-L92)。|
|模型 ID 的解释分散：[工厂](../../service/src/main/java/com/nekospeak/tts/engine/EngineFactory.kt#L19-L79)选实现，[默认值](../../data/src/main/java/com/nekospeak/tts/data/SpeechModelDefaults.kt#L5-L40)选默认及兼容音色，[模型目录](../../data/src/main/java/com/nekospeak/tts/data/ModelRepository.kt#L195-L288)列安装资产。三者都认识 Supertonic 和 MOSS，但下载清单不负责创建会话。|有新可选模型时须对齐这三处，并检查[服务的音色识别](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt#L898-L902)。候选做法：让选择规则共用同一模型识别结果，资产仍由目录维护。保留显式 ID 优先、旧 OmniVoice 清理、Piper 前缀携带音色、未知 ID 回落 Kokoro；不要把这些改成精确键查表。|
|两个引擎已复用 `SentenceBuffer` 来分句：[Kokoro](../../engines/src/main/java/com/nekospeak/tts/engine/KokoroEngine.kt#L89-L99)用 20/250 字符参数；[Piper](../../engines/src/main/java/com/nekospeak/tts/engine/piper/PiperEngine.kt#L224-L249)用 10 和设备建议上限，还跟踪原文位置，[交付音频前报告范围](../../engines/src/main/java/com/nekospeak/tts/engine/piper/PiperEngine.kt#L374-L375)。|新模型需要按字符切句才复用该工具。不把分句提前到服务，否则会替引擎决定块大小，也可能改变阅读器高亮的原文偏移。|
|ONNX 是部分引擎使用的模型运行环境。[Kokoro](../../engines/src/main/java/com/nekospeak/tts/engine/KokoroEngine.kt#L483-L485)、[Pocket](../../engines/src/main/java/com/nekospeak/tts/engine/pocket/PocketTtsEngine.kt#L233-L258)、[Supertonic](../../engines/src/main/java/com/nekospeak/tts/engine/supertonic/SupertonicEngine.kt#L151-L159)、[MOSS](../../engines/src/main/java/com/nekospeak/tts/engine/moss/MossNanoEngine.kt#L725-L741)已向同一管理器申请会话。|新 ONNX 实现可复用管理器；模型文件、会话键、图的执行顺序及释放仍归各实现。不要让通用合成接口依赖 ONNX，否则使用其他运行环境的新实现也会被绑住。|

## 看起来相似，但不能互换的部分

|引擎|应保留的差异及对新实现的影响|
|---|---|
|Kokoro / Kitten|[工厂](../../service/src/main/java/com/nekospeak/tts/engine/EngineFactory.kt#L63-L78)返回同一实现；[实现](../../engines/src/main/java/com/nekospeak/tts/engine/KokoroEngine.kt#L83-L118)分会话键，并处理音色数据及回落。新增相近变体先核对模型和音色格式，不能仅凭共用类就假定权重通用。|
|Piper|[文本处理](../../engines/src/main/java/com/nekospeak/tts/engine/piper/PiperEngine.kt#L243-L259)依赖模型配置中的发音语言和音素映射；[采样率和音色](../../engines/src/main/java/com/nekospeak/tts/engine/piper/PiperEngine.kt#L406-L410)来自配置和实例音色。新引擎不要继承 Piper 的音素编号或默认 22050 Hz。|
|Pocket|[合成入口](../../engines/src/main/java/com/nekospeak/tts/engine/pocket/PocketTtsEngine.kt#L943-L954)把回调交给自身生成路径；[音色克隆](../../engines/src/main/java/com/nekospeak/tts/engine/pocket/PocketTtsEngine.kt#L1683)和[能力声明](../../engines/src/main/java/com/nekospeak/tts/engine/pocket/PocketTtsEngine.kt#L1828)是可选能力，而非新引擎必需功能：[接口默认关闭](../../core/src/main/kotlin/com/nekospeak/tts/engine/TtsEngine.kt#L60-L66)。|
|Supertonic / MOSS|前者用[四个推理会话和配置采样率](../../engines/src/main/java/com/nekospeak/tts/engine/supertonic/SupertonicEngine.kt#L151-L159)，会[交付静音间隔和音频块](../../engines/src/main/java/com/nekospeak/tts/engine/supertonic/SupertonicEngine.kt#L238-L267)；后者从[编解码配置取采样率并加载分词器](../../engines/src/main/java/com/nekospeak/tts/engine/moss/MossNanoEngine.kt#L169-L175)，[仅在非空且未取消时交付](../../engines/src/main/java/com/nekospeak/tts/engine/moss/MossNanoEngine.kt#L183-L203)。新增实现应决定自己的分块和取消检查位置，不能假设每个引擎都逐句或逐词报告。|
|Matcha（未接入工厂）|[现有实现](../../app/src/main/java/com/nekospeak/tts/engine/matcha/MatchaTtsEngine.kt#L61-L104)校验英语、音色、22050 Hz 及速度，按音素拆块；不是字符分句。[工厂](../../service/src/main/java/com/nekospeak/tts/engine/EngineFactory.kt#L31-L79)尚不识别此模型，不能因类存在就展示为可用。[后端接入决策](../adr/ADR-006-additive-model-backends.md#L9-L33)要求独立验证具体模型，新增后端不替换旧引擎。|

复核方法：从工厂的每个返回分支进入对应实现，查 `synthesize`、`getSampleRate`、`onAudioAvailable`；再分别查 `SentenceBuffer(` 和 `OnnxRuntimeManager.getOrCreateSession`，可区分已经复用的工具与仅形式相似的模型步骤。本次没有运行模型，不推断音质、延迟或取消时延。
