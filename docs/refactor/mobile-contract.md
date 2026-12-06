# 新引擎如何兼容 Android 调用方

范围：任务 1 验收的本地工作树（HEAD `7da75c4c`），只看 Android 系统朗读服务与应用设置。下表是按源码走读得到的验收预期，不是真机测试结果。`example_v1` 是假设的新引擎，当前没有实现。

## 系统入口与设置

阅读器仍向同一个 Android 文字转语音服务发请求，不需要知道内部引擎。保留[服务声明](../../app/src/main/AndroidManifest.xml#L25-L39)中的 `.NekoTtsService`、`TTS_SERVICE` 动作、绑定权限和引擎元数据。设置页从语音模型列表取候选项，按安装状态决定保存或跳转；Piper 的内置选项同时保存模型和音色。见[设置选择](../../app/src/main/java/com/nekospeak/tts/ui/screens/SettingsScreen.kt#L63-L96)、[Piper 选项](../../app/src/main/java/com/nekospeak/tts/ui/screens/SettingsScreen.kt#L132-L144)。

保留私有配置 `nekospeak_prefs`、字符串键 `current_model` 和 `current_voice`；缺省模型是 `kokoro_v1.0`，缺省音色是 `af_heart`。修改模型或 CPU 线程数触发服务重新加载，修改音色在下次合成时读取。见[存储与旧值转换](../../data/src/main/java/com/nekospeak/tts/data/PrefsManager.kt#L11-L63)、[默认音色](../../data/src/main/java/com/nekospeak/tts/data/KokoroVoiceCatalog.kt#L9)、[监听器](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt#L92-L104)。

| 输入或操作 | 可观察结果与检查位置 |
|---|---|
| 升级前原始 `current_model=misaki`，音色仍为 `af_heart` | 读取模型为 Kokoro；读取转换不要求立即改写原始键。`libtashkeel`、`misaki_bart`、`espeak`、`espeak-ng` 同样处理。|
| 原始模型为 `OmniVoice_old`；另用 `unknown_v1` 对照 | [工厂](../../service/src/main/java/com/nekospeak/tts/engine/EngineFactory.kt#L19-L79)均返回 Kokoro；前者回写 `kokoro_v1.0`，后者走默认分支，不改写键。|
| 已选内置 `piper_en_US-amy-low`，重启应用 | 配置仍保留该模型及 `en_US-amy-low` 音色；工厂用去掉 `piper_` 的 ID 创建 Piper。|
| 未来：点未安装的 `example_v1`，安装后再点并重新打开设置 | 第一次进入模型管理，旧选择不变；第二次保存新 ID，重开仍选中。工厂必须实际创建新引擎，而非仅在 UI 增加选项；当前该 ID 会走 Kokoro 默认分支。|

## 合成生命周期：从阅读器观察什么

以下回调均指服务交给 Android 框架的 `SynthesisCallback`，不是承诺阅读器收到同名事件。实际扬声器或蓝牙路由由框架决定。可在验收时记录回调顺序、采样率、声道数、每段字节数及结束状态。

| 输入或操作 | 预期结果 |
|---|---|
| 空白 `" "`；对照空引用 | 空白返回 `start → done`，没有音频，采样率取当前引擎或 16000 Hz；服务拿到空引用则直接 `error`。[请求入口](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt#L533-L556) |
| 可用引擎，朗读 `hello`；预览音色 A 与请求音色 B 均可用，语速 500 | 服务把 A、原文、限幅后的速度 4.0 传给引擎；无预览才读请求音色。所选请求音色不可用时，Pocket 可直接用保存的音色（支持按需加载），其他引擎依次试保存音色、列表首项、空值。[参数选择](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt#L640-L679)、[调用](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt#L692-L735) |
| 未来：已安装且初始化成功的 `example_v1` 对 `hello` 产生非空音频 | 系统入口不变；`start` 声明引擎采样率、16 位单声道 PCM（未压缩采样数据），随后 `audioAvailable` 每段不超过框架的 `maxBufferSize`，正常完成一次 `done`。[回调管道](../../service/src/main/java/com/nekospeak/tts/engine/SynthesisCallbackPipeline.kt#L49-L147) |
| 已开始输出时调用停止；另测主引擎抛异常 | 停止取消当前管道并通知引擎；活动管道收到 `error` 后不能再发 `done`。异常路径也结束前台播放并报告错误。服务销毁时解除设置监听并释放引擎。[停止](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt#L525-L531)、[管道状态](../../service/src/main/java/com/nekospeak/tts/engine/SynthesisCallbackPipeline.kt#L127-L160)、[销毁](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt#L242-L262) |
| 非空输入、选中引擎未初始化 | 本次尝试内置 Piper Amy Low，并非将保存的模型改为 Piper；若备用初始化也失败，直接 `error`。这与已初始化引擎在合成中抛错不同，不承诺所有失败都重试。[备用引擎分支](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt#L558-L637) |

未验证：真机初始化时序、实际可听音频、第三方阅读器显示的终态。切换模型和发起合成同时发生时，服务会在锁内复查引擎，可能跳过合成；不能把「正常请求产出音频」推广到这一竞态。见[切换检查与完成分支](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt#L699-L728)。
