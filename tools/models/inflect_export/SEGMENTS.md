# 时长分段：实测通过的边界与失败的动态长度

复用[固定参考模型](../inflect_reference/README.md)、[已验证的输入约束和循环层](DENSE.md)。仅主机 CPU，ONNX opset 18，ONNX Runtime 1.18.0；不是设备合成。模型、ONNX 与测试张量仅在本机临时目录。

**可用的小段。** 将原预测第 44 行 `duration_proj → sigmoid → sum → masked_fill` 独立导出，真实输入是 PyTorch 上游产生的 hidden 和 mask。一个具有动态序列轴的 ONNX 图对下列四组均运行；图输出交回未经改写的原第 45–55 行执行有限性、溢出、帧数及对齐检查，后段仍由 PyTorch 运行。每组 `dur/asr/F0/N` 对原版逐元素比较，`rtol=atol=1e-5`，帧数完全相等。

|音素数|预设|帧数|时长最大绝对误差|
|---:|---|---:|---:|
|25|hope|74|1.431e-6|
|25|sophia|74|9.537e-7|
|27|hope|79|7.153e-7|
|27|sophia|79|9.537e-7|

分别将 ONNX 输出的第一个时长替换为 NaN、正无穷；两者都报原错误 `Invalid predicted duration`。对齐函数调用次数断言为零。未放宽保护，也没有把真实时长换成常量。

**更大前段的最小反例。** 将单条无填充的 tokens→durations 整段导出，声明序列轴动态 3–512。导出器写出了 ONNX 文件；并非动态导出成功。ORT 1.18.0 实际读出的 `t` 形状是 `[1,27]`，同一 27 项输入对音色 0 和 1 的计算均与原时长匹配；同一图换成合法的 25 项输入，返回 `INVALID_ARGUMENT ... index: 1 Got: 25 Expected: 27`。这不是时长检查失败，而是输入在进入图时已被拒绝。输入须继续经上游单样本、长度与音色校验，本实验未构建 Android 宿主。

**决定：** 保留小段及故障注入作为后续基线，停止把当前完整前段当作动态产品图。换路线时先定位第一个把序列宽度特化为 27 的导出操作，或选能产生动态循环图的导出方式；必须让同一 ORT 图处理这两种长度，不能手改输入形状声明后就算通过。预测后段、解码与实际 Android 运行均未导出或验证，本次不产生新语音。

在仓库根复跑；未保留临时环境的机器先按[参考环境](../inflect_reference/README.md)与[导出环境](README.md)重建并替换 T、E。D 由本次运行唯一创建：

```sh
T=/tmp/inflect-check-Kq6o3XWd; E=/tmp/inflect-export-biW26HBf; D=$(mktemp -d)
python3 tools/models/verify_inflect.py "$T/release" || exit 1
uv pip install --python "$T/env/bin/python" --target "$D/ort" onnxruntime==1.18.0 numpy==1.26.4 || exit 1
rc=0; PYTHONPATH="$E/deps" HF_HUB_OFFLINE=1 TORCH_FORCE_WEIGHTS_ONLY_LOAD=1 "$T/env/bin/python" -B tools/models/inflect_export/segment_probe.py --try-prefix "$T/release" "$D/out" "$D/ort" >"$D/log" 2>&1 || rc=$?
python3 - "$D/log" "$rc" <<'PY'
from pathlib import Path
import sys
s=Path(sys.argv[1]).read_text(); assert sys.argv[2]=='4' and s.count('hybrid matches')==4 and s.count('rejected before alignment')==2 and s.count('prefix ORT matched')==2 and 'Got: 25 Expected: 27' in s
print('Reproduced dynamic head and specialized full prefix.')
PY
```

不加 `--try-prefix` 只执行小段，预期退出 0。原始完整实验日志位于 `/tmp/inflect-segment-l22FaNSn/final.log`。