# Inflect：时长图到声学输出（主机 CPU）

实际路径：参考 Python 前端把原文转为编号 → 已验收的同一[动态前段](DYNAMIC_PREFIX.md)（SHA-256 `fbff7a2acf5cf107c228e179184262dff3d548f6f69efff57d6e5876a7e63d30`）在 ONNX Runtime 1.18.0 输出时长 → 宿主检查形状、有限性、幅度与帧数上限，按原规则舍入、至少一帧，生成对齐矩阵 → 同一份 ONNX 后段（此次摘要 `82b7484a9d4abc007f36e53ac9c4508fb83806f6e8744ae57ca95d2587528286`）在同版运行时输出 ASR 特征、F0 基频及 N 噪声。仅限单条无填充、合法音素及音色、速度 1。对齐调用上游无权重的张量操作，宿主使用 PyTorch 实现，并非 Android 原生实现。

前段不返回隐藏状态；后段内部**从输入编号重新计算** BERT、文本特征和音色表示，消费实际对齐矩阵，未注入 Python 模型中间量。代价是两图重复编码，未测延迟/内存。原版 `predict_once` 只在两个运行时都返回后调用，用于比较，而非生成输入。四组对齐矩阵逐元素完全相同。

|输入|音色索引|帧数 F|ASR 最大绝对误差|F0 最大绝对误差|N 最大绝对误差|
|---|---:|---:|---:|---:|---:|
|The right window is closed.（27 项）|0|79|1.461e-6|9.156e-5|2.862e-6|
|同句|2|96|1.461e-6|9.156e-5|3.815e-6|
|The left door is open.（25 项）|0|74|1.252e-6|9.156e-5|3.815e-6|
|同句|2|89|1.252e-6|9.156e-5|4.292e-6|

三个输出形状分别严格为 `[1,512,F]`、`[1,2F]`、`[1,2F]`，每个元素与原版满足 rtol=1e−4、atol=1e−5；误差表为实测值向上取整。没有改变已测输入的对齐或帧时钟，因此满足解码前接口。本次没有将张量送入桥接层/声码器；误差是否影响最终 PCM 和听感仍未知，不是已生成语音或 Android 接入。未上传权重或图。

复跑：从仓库根执行，环境缺失时按[参考模型](../inflect_reference/README.md)、[导出依赖](README.md)、[隔离 ORT](SEGMENTS.md)与[前段](DYNAMIC_PREFIX.md)重建，替换路径。

```sh
set -eu
T=/tmp/inflect-check-Kq6o3XWd; E=/tmp/inflect-export-biW26HBf; O=/tmp/inflect-segment-l22FaNSn/ort
P=/tmp/inflect-dynamic-rWm0Gvqf/test/prefix.onnx; D=$(mktemp -d)
python3 tools/models/verify_inflect.py "$T/release"
PYTHONPATH="$E/deps" HF_HUB_OFFLINE=1 TORCH_FORCE_WEIGHTS_ONLY_LOAD=1 "$T/env/bin/python" -B tools/models/inflect_export/acoustic_probe.py "$T/release" "$P" "$O" "$D/out"
sha256sum "$P" "$D/out/tail.onnx"
```

预期退出 0，12 行误差；原始本机输出位于 `/tmp/inflect-acoustic-zcoDX2sw/log`。