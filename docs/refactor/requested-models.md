# 四个指定模型：Android 接入前还缺什么

只读调查。四个 Hugging Face 模型 API 均返回 HTTP 200；以下链接固定到各自返回的提交。核对的是发布者提供的文件和推理说明，未下载权重、未执行模型或远端代码、未在设备上测音频。**没有一项因此成为已支持的用户选项。**

| 候选 | 建议先验证什么 | 不应据此推断 |
|---|---|---|
| Paradee v1.3 | 优先比对多语言前端，单张图已有波形输出 | 沿用 Kokoro 音色名不等于沿用其音色向量 |
| nano-edge v2.2 | 分别比对前端、三张推理图及宿主逻辑 | 有 ONNX 不等于一张图读原文出声 |
| Inflect Mini v3 | 先限定原生预设音色，确定可移植的推理路径 | 仓库的 Apache 标签不能覆盖全部组件 |
| Reverb | 先确认权重使用场景及音频解码器，再考虑设备后端 | 生成语音编码不是生成 PCM，非商业权重不是商用许可 |

应用接点：现有[工厂](../../service/src/main/java/com/nekospeak/tts/engine/EngineFactory.kt#L19-L79)未以这四个名字分派；未知 ID 回落到 Kokoro。[扩展计划](plan.md#L15-L28)区分资产目录、实际引擎、音色兼容与系统/试听入口。[服务](../../service/src/main/java/com/nekospeak/tts/NekoTtsService.kt#L692-L726)消费引擎的波形与采样率。下列均为未来隔离验证，不改默认引擎、不在验证前开放设置项。

### Paradee-8M-v1.3 · `b569f5efb789af5ba643a44af348427242ceb784`

- [模型卡和文件说明](https://huggingface.co/sahilmahendrakar/Paradee-8M-v1.3/blob/b569f5efb789af5ba643a44af348427242ceb784/README.md)：参考入口 `Paradee()(text, voice=...)` 的调用方式以卡中实例为准，结果按 24 kHz 写 WAV。Android 候选最少需 `onnx/paradee_int8.onnx`、`config.json` 与对应语言的文本前端；不用训练用的两个 `.pt`。英文需匹配美英词典，印地语、法语、西班牙语需匹配 eSpeak NG 经 Misaki 转换后的音素。图吃带首尾零的 `input_ids`（总长 ≤512）、浮点速度及整数音色索引，输出单声道浮点 `waveform`。
- 分发：[权重仓库许可](https://huggingface.co/sahilmahendrakar/Paradee-8M-v1.3/blob/b569f5efb789af5ba643a44af348427242ceb784/LICENSE)与[作者代码许可](https://api.github.com/repos/sahilmahendrakar/paradee/license)均为 Apache 2.0；分发时保留许可证、适用声明和修改说明。不能用模型许可代替单独打包的前端许可。
- **下一步：** 同一短句分别用美音与英音，再用一个法语句；逐项对照参考前端的音素 ID、两端零、音色索引。通过后再将图的 24 kHz 波形交给服务，听辨两句不同文本；任何前端不匹配的语言暂不列为支持。

### nano-edge-tts-standalone · v2.2 · `05a5440992f07bf80ebf74943141ee84c8939ed0`

- [发布说明、许可鸣谢及参考入口](https://huggingface.co/drmhse/nano-edge-tts-standalone/blob/05a5440992f07bf80ebf74943141ee84c8939ed0/README.md)：英文，28 个音色；PyTorch 的 `nano_tts.py` 和 [ONNX Runtime 参考程序](https://huggingface.co/drmhse/nano-edge-tts-standalone/blob/05a5440992f07bf80ebf74943141ee84c8939ed0/onnx_tts.py)都以原文、音色生成 24 kHz 波形。后者需配置、`voices.safetensors`、`nano_frontend.py`、前端资源、文本编码、按帧计算和解码三张图。宿主还负责传噪声；不能把第一张图当作完整引擎。
- 分发：[根许可](https://huggingface.co/drmhse/nano-edge-tts-standalone/blob/05a5440992f07bf80ebf74943141ee84c8939ed0/LICENSE)和[代码许可](https://huggingface.co/drmhse/nano-edge-tts-standalone/blob/05a5440992f07bf80ebf74943141ee84c8939ed0/code/LICENSE)为 Apache 2.0；另保留前端数据来源及适用声明，包括 spaCy 模型 MIT、g2p_en Apache、CMUdict BSD。卡中说明未包含 eSpeak NG 代码，不可据此推断新增依赖也无需检查。
- **下一步：** 从美音、英音各取一例，固定权重、词性标签、音色向量及噪声输入，比较参考程序与移动适配的编码、帧长和最终波形；逐步定位误差，最后验收两句朗读，不引入整个训练目录。

### Inflect-Mini-v3 · `fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6`

- [发布者运行说明](https://huggingface.co/owensong/Inflect-Mini-v3/blob/fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6/README.md)与[发布树](https://huggingface.co/owensong/Inflect-Mini-v3/tree/fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6)：参考方案是完整 v3 包、Python 3.12、CPU 或 CUDA 的 PyTorch 环境；不是同名 GitHub 旧库。`run.py speech` 接受原文和六个英语预设音色之一，原生 24 kHz WAV；48 kHz 增强另选。`core` 含前端、基线权重、选择配置及推理代码；单拿 `weights.pt` 不能替代入口。未核实可供本应用直接加载的端到端图。
- 分发：[当前授权](https://huggingface.co/owensong/Inflect-Mini-v3/blob/fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6/LICENSING.md)覆盖作者自有源码及明确列出的自有权重，为 Apache 2.0，取代早期对这些材料的评估限制；[核心范围](https://huggingface.co/owensong/Inflect-Mini-v3/blob/fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6/core/LICENSE_SCOPE.json)不等于第三方重新授权。NVIDIA OpenMDW、MIT、CC BY-SA 等按组件保留；声音、录音及人格权未授予。调音器的特定嵌入编码器另受 CC BY-SA 3.0 约束，不随预设语音一起默认分发。
- **下一步：** 仅针对基础预设音色，审阅 CPU 入口列出实际读取的权重、前端、组件和各自许可；对一组两句英语固定音色建立 24 kHz 对照，再验证选定的移动推理后端。未产出可比对波形前不接工厂；不以增强或事件样音代替自由文本。

### Reverb-TTS · `d0dd065f2a7147ba6509007409200c802fe720b3`

- [模型卡的运行、后端与许可说明](https://huggingface.co/software-mansion/Reverb-TTS/blob/d0dd065f2a7147ba6509007409200c802fe720b3/README.md)及[文件树](https://huggingface.co/software-mansion/Reverb-TTS/tree/d0dd065f2a7147ba6509007409200c802fe720b3)：Python `reverb-tts` 可用 `preset_voice` 选预编码音色，`generate(text, voice, language)` 得波形并按 `tts.sample_rate` 写 WAV。Android 的另一条候选路径是 ExecuTorch 的 Vulkan 或分芯片 QNN `.pte`、文本 tokenizer、预设音色 JSON、文本规范化和独立音频解码器。`.pte` 不含解码器；需另核 [Higgs Audio v2 codec](https://huggingface.co/eustlb/higgs-audio-v2-tokenizer)。iPhone 编码速度不能作 Android 端到端速度。
- 分发：[作者代码许可](https://api.github.com/repos/software-mansion-labs/Reverb-TTS/license)为 Apache 2.0，**权重仅 [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/)**，要求署名、仅非商业使用；不能把代码许可用于商用权重。预设音色外的参考声音还需本人同意。独立 codec、运行时和音色资产的分发依据须逐项核对，不因 `.pte` 可下载而随包发布。
- **下一步：** 先记录目标分发场景和相应授权；商业分发没有额外授权即停止该路径。符合许可的隔离验证再固定一个目标芯片、匹配程序及 codec，用预设音色对两句原文记录编码与解码后的采样率、非空 PCM、可辨内容；仅能生成编码或不匹配设备均不算通过。

复核方法：对每个仓库执行只读 HTTP GET `https://huggingface.co/api/models/<作者>/<仓库>`，对照 `sha`、`siblings` 文件清单及固定版本的模型卡/许可。若 `main` 已前移，请用上述固定提交复查。所有设备适配、速度和听感仍待单独验证。
