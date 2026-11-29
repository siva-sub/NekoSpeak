# 固定声学双图 → 原生解码 → 主机 WAV

[前段与后段](ACOUSTIC.md)均复用已验收图，启动时检查各自 SHA-256。两次 ORT 1.18.0 CPU 会话之间由宿主做合法性检查与对齐。解码只读取后段实际返回的 ASR 特征、F0 基频、N 噪声；不向桥接层补入原版特征。按照固定版 `mini_singlepass_20261027.py:86–103`，由音色、编号长度和原风格库选出 style，经原 PyTorch `bridge.forward_hidden`、该音色的 `_affines` 和 `generator` 生成浮点波形。生成器使用独立 CPU 随机状态、种子 42；参考路径随后才调用 `delivery.synthesize_ids`，同样重新从种子 42 开始。均为 `base/canonical`，无 pitch polish、无增强。

|输入|音色|声学帧 / WAV 采样|浮点最大绝对误差|均方根误差|信噪比 dB|PCM16 最大码差|
|---|---|---:|---:|---:|---:|---:|
|The right window is closed.|hope|79 / 47400|0.004861|0.0001964|47.20|160|
|同句|cassidy|96 / 57600|0.007281|0.0002465|46.64|238|
|The left door is open.|hope|74 / 44400|0.004792|0.0002308|45.44|157|
|同句|cassidy|89 / 53400|0.014235|0.0006329|38.19|467|

八份实际 WAV（四份混合、四份参考）独立读取均为 24000 Hz 单声道，每声学帧恰好 600 个采样；全部浮点有限、峰值在 (0,1)，量化后非静音。误差按相同采样位置计算，无对齐、增益补偿或去除静音；最大码差是 int16 转为 int32 后相减。原生 hope 两份完整文件的 SHA-256 与[既有主机基线](../inflect_reference/README.md)一致。混合输出并非逐位等于原生，误差因音色与文本而异；未作听辨或设定发布质量阈值，不声称听感等价。

**移动端缺口**：下一个可独立验证的移植单元是桥接层（ASR/F0/N＋音色→隐藏特征），之后还要移植含音色变换、随机激励及波形生成的声码器，用相同随机输入逐级对照。参考 Python 文本前端、宿主对齐和风格选择也要有移动实现。仅声学两图现已在主机 ORT 执行，本实验不是纯 ORT 或 Android 运行。

## 复跑

使用[上一实验](ACOUSTIC.md)中的模型、运行时及两个图，若临时目录消失，先按链接重建。禁网合成，新建输出目录，不把图、权重或 WAV 放进仓库：

```sh
set -eu
T=/tmp/inflect-check-Kq6o3XWd; P=/tmp/inflect-dynamic-rWm0Gvqf/test/prefix.onnx; G=/tmp/inflect-acoustic-zcoDX2sw/out/tail.onnx
E=/tmp/inflect-export-biW26HBf; O=/tmp/inflect-segment-l22FaNSn/ort; D=$(mktemp -d)
python3 tools/models/verify_inflect.py "$T/release"
PYTHONPATH="$E/deps" HF_HUB_OFFLINE=1 TORCH_FORCE_WEIGHTS_ONLY_LOAD=1 "$T/env/bin/python" -B tools/models/inflect_export/acoustic_probe.py "$T/release" "$P" "$O" "$D/out" --decode-tail "$G"
sha256sum "$D/out"/*.wav
```

预期退出 0，四行 `decoded`，每组一对 WAV；本次实测日志 `/tmp/inflect-decode-jcWj0Wj8/log`。