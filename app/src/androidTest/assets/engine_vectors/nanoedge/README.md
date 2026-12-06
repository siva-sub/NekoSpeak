# nano-edge：输入及本地资产校验（不是合成测试）

依据：[固定版本的文件树](https://huggingface.co/drmhse/nano-edge-tts-standalone/tree/05a5440992f07bf80ebf74943141ee84c8939ed0)、[同版本参考程序](https://huggingface.co/drmhse/nano-edge-tts-standalone/blob/05a5440992f07bf80ebf74943141ee84c8939ed0/onnx_tts.py)。独立校验不下载任何内容，不执行模型包里的代码。仓库内仅保存校验和及自编英文短句，不含权重。前端来源和分发注意事项见[模型评估](../../../../../../docs/refactor/requested-models.md#L20-L24)。

从项目根目录运行：

```sh
python3 tools/models/verify_nanoedge.py --vectors-only
python3 tools/models/verify_nanoedge.py --model-dir "$LOCAL_MODEL" --vectors app/src/androidTest/assets/engine_vectors/nanoedge
```

第一条仅检查固定用例与清单。第二条需在本地准备固定版本的真实文件，含三张合成图、各自的外部权重、两种英语所需前端资源、配置和音色文件。真实文件 19 项校验通过退出 0；在临时副本中拿走 `onnx/decoder.onnx` 或用非空占位文件代替，两次均退出 1。不能用空文件模拟成功。

**尚无推理中间量实测值。** 有权使用匹配资产并审阅执行环境后，逐句逐块取得以下对照，再测试移动端，不得以资产通过替代任一阶段：

1. 前端：按每句固定音色选美音/英音，保存音素编号 `ids`、对应词性编号 `tags`、按参考处理器选中的音色行号及向量摘要；不可用手填词性当期望。
2. 文本编码图：固定速度 1.0，记录 `hidden`、`feat` 的形状和值，以及各音素时长 `dur`。
3. 帧计算图：以 `sum(dur)` 构造帧输入，核对 `asr`、`f0`、`energy` 的形状、帧数和值。
4. 解码图：按固定用例给定的浮点常量填充整条 noise 和 jitter 数组（参考程序允许显式传入，不依赖跨运行时随机数）；保存 24 kHz 波形长度、是否全部有限、非静音及参考样本。该噪声仅用于可重复对比，不作为自然度评价。
