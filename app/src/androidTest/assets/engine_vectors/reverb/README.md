# Reverb：设备推理前的本地文件检查

在仓库根运行 `python3 tools/models/verify_reverb.py vulkan /path/to/local-assets`。也可传 `qnn-v69`、`qnn-v73`、`qnn-v75`、`qnn-v79`、`qnn-v81`；必须按实际 Qualcomm 芯片选择，不会用别的程序顶替。范围仅 [Reverb 模型卡](https://huggingface.co/software-mansion/Reverb-TTS/blob/d0dd065f2a7147ba6509007409200c802fe720b3/README.md) 明列的 Android Vulkan/QNN。固定一个英语预设音色，不处理克隆或所有语种。

本地目录按 [Reverb 固定发布树](https://huggingface.co/software-mansion/Reverb-TTS/tree/d0dd065f2a7147ba6509007409200c802fe720b3) 保留对应设备程序、`model/tokenizer.json`、`model/tokenizer_config.json`、`voices/en_female_narrator.json`；在 `codec/` 下放[独立 Higgs Audio v2 解码器源资产](https://huggingface.co/bosonai/higgs-audio-v2-tokenizer/tree/815a03f1b57dcb5ae918db415f22cd0c8a6f0f54)的 `config.json`、`preprocessor_config.json`、`model.safetensors`。上游引用的[镜像说明](https://huggingface.co/eustlb/higgs-audio-v2-tokenizer/blob/0e3a9177c2991016b8e5e17d23aa474ee665bef2/README.md)指向 Boson；两边权重的 LFS SHA-256 一致。本工具不自动获取任何文件。[指纹清单](fingerprints.json)取自两个固定提交的 Hub `revision/<sha>?blobs=true`，大文件核对 SHA-256，普通 Git 文件核对含 blob 头的对象摘要，所有文件核对字节数。

退出 0 仅表示所选 7 个参考文件与固定版本相符；缺少或损坏文件非零并列出原因。音频解码器权重不是已编译的 Android 解码实现。尚须验证：目标芯片与 ExecuTorch/Vulkan 或 QNN 运行时相容、输入文本规范化、实际运行匹配的解码实现、两句不同文本产生可辨的 PCM 波形。设备程序只输出编码，不是音频。`python3 app/src/androidTest/assets/engine_vectors/reverb/check_fixture.py` 用临时模拟文件覆盖齐备、缺程序、缺解码器和同长度损坏，不能代替这些步骤。

**许可分别处理**：[Reverb 代码](https://github.com/software-mansion-labs/Reverb-TTS/blob/main/LICENSE) Apache-2.0；模型卡标明权重 CC BY-NC 4.0，需署名，商业使用需另获许可。权重许可不覆盖所有参考声音、人声权利与运行时。Higgs 解码器使用独立的 [Boson Higgs Audio 2 Community License](https://huggingface.co/bosonai/higgs-audio-v2-tokenizer/blob/815a03f1b57dcb5ae918db415f22cd0c8a6f0f54/LICENSE)，并引用 Meta Llama 3 条款，含再分发声明及特定用户规模的额外许可要求。未判定具体产品满足分发条件；检查器不授予许可。本目录没有模型权重、程序或录音。
