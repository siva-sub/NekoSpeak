# Inflect 的音素→时长前段：同一个 ORT 模型处理三种长度

**固定发生在哪里。** 用 `TORCH_LOGS=dynamic` 对旧的 `--try-prefix` 记录形状事件：先给 `t.size(1)` 创建范围 `[3,512]` 的符号 s21，第一次增加宽度等式是在 LSTM 分解时的 `Eq(s21,27)`。打开 `TORCHDYNAMO_EXTENDED_DEBUG_GUARD_ADDED='Eq(s21, 27)'` 后的栈是原版 `predict_once:40 → kokoro/modules.py:168 block(x) → torch/nn/modules/rnn.py:1169 → torch/_decomp/decompositions.py:3653 one_layer_lstm → Tensor.__iter__ / unbind(0)`。转换器把沿时间轴迭代特化为样例步数；固定不是分词器造成，也不是 ORT 自行限制。只有一个双向 LSTM、输入 `(1,27,4)` 的最小 Dynamo 导出同样加上宽度等于 27 的约束。

**修改只在导出方式。** `--dynamic-prefix` 复用此前验证过的单条无填充预测前段与时长投影表达式，不重新导出投影小图。改用 PyTorch 2.11 的 TorchScript ONNX 导出通道（`dynamo=False`）及动态时间轴，输出为 opset 18，图中实测有 **2 个 ONNX LSTM** 而不是按样例展开时间步。ORT 1.18.0 CPU 加载；`t` 声明形状 `[1,tokens]`，零个外部权重文件。导出以第二句、音色 1 为例，仅执行一次。每次执行前以原文真实转换编号、不截断、不填充；每次执行后重算同一图文件 SHA-256 并检查未变。

|句子|含边界编号数|hope 最大绝对误差|sophia 最大绝对误差|
|---|---:|---:|---:|
|The right window is closed.|27|1.9074e-6|1.4306e-6|
|The left door is open.|25|1.9074e-6|1.9074e-6|
|Rain fell.|12|9.5368e-7|2.8611e-6|

六次 SHA-256 同为 `fbff7a2acf5cf107c228e179184262dff3d548f6f69efff57d6e5876a7e63d30`。逐组对照同输入、原打包 PyTorch 路径的 `dur`，形状均为 `[1,编号数]` 且通过逐元素 `rtol=atol=1e-5`。torch 导出时有注意力掩码常量和 LSTM 警告；不能外推到多样本、有填充或任意极端长度。图只生成时长，不是完整预测或音频。调用方仍须保留长度/音色、有限性与帧上限等原有检查；未发布图，未改产品或验证 Android。该导出通道有弃用提示，改变 PyTorch 或运行时版本后必须重跑。

**复跑**：沿用[参考环境](../inflect_reference/README.md)、[导出依赖](README.md)及[ORT 1.18 隔离依赖](SEGMENTS.md)。从仓库根执行：

```sh
T=/tmp/inflect-check-Kq6o3XWd; E=/tmp/inflect-export-biW26HBf; O=/tmp/inflect-segment-l22FaNSn/ort; D=$(mktemp -d)
python3 tools/models/verify_inflect.py "$T/release" || exit 1
PYTHONPATH="$E/deps" HF_HUB_OFFLINE=1 TORCH_FORCE_WEIGHTS_ONLY_LOAD=1 "$T/env/bin/python" -B tools/models/inflect_export/segment_probe.py --dynamic-prefix "$T/release" "$D/out" "$O"
```

预期退出 0、六行 `prefix ORT matched`，同一次导出的摘要在六行相同。核实旧约束可换回 `--try-prefix` 并把输出目录换成新目录，设置前述两个追踪环境变量，预期旧路径退出 4、报告 `Got: 25 Expected: 27`。符号名称可能随环境改变，应先读形状日志获取当前等式。此次原始日志位于 `/tmp/inflect-dynamic-rWm0Gvqf/{trace,test}.log`。
