# Inflect：保留长度和音色校验后的 ONNX 导出实验

在[上一实验](LENGTH.md)的宿主入口中增加可选的 `--speaker-preflight`。调用**原发布包**的 `_speaker_ids`，把返回的规范化张量传给预测函数；不重新定义音色范围。预测函数内存副本只移出这一次调用。`None` 仍取原函数默认槽 0（预测阶段的默认值，不是公共 CLI 默认音色），显式输入仍须是形状 `[batch]` 的 long 型张量且 `0 <= id < speaker_count`；设备转换保留。未设置新开关时保持上一实验。

**实测等价性。** CPython 3.12.11、PyTorch 2.11.0+cpu。在含边界符的 25 和 27 个音素编号上，分别检查默认值和 0–5 六个音色；每次都把适配版三个输出 `asr/F0/N` 与使用同一输入的原版逐元素比较，绝对及相对容差均为零，全部通过。hope 的输出时间维分别为 74/148/148 和 79/158/158。索引 −1、6、非张量、浮点张量、错误形状的张量，两版均报相同 ValueError；长度 0、28、26 的三组旧保护也仍匹配。

**首个剩余错误已经不是输入校验。** 动态音素宽度 3–512、ONNX opset 18，导出退出 1，无 ONNX 文件。实际调用到 [文本编码器第 165–170 行](https://huggingface.co/owensong/Inflect-Mini-v3/blob/fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6/core/baseline/models/mini/code/kokoro/modules.py#L165-L170)：`pack_padded_sequence → block(x)`。PyTorch LSTM 在 `rnn.py:1098` 构造初始隐状态 `torch.zeros(...)` 时报告 `TypeError: zeros(): argument 'size' failed to unpack the object at pos 2 ... got FakeTensor`。失败发生在 PyTorch 捕获阶段，而非 ONNX Runtime 拒绝 LSTM。无图可供目标运行时加载，不存在导出的中间张量或 WAV，也没有 Android 运行结果。

**哪些校验能前置。** 已移动的只有请求自带的 tokens/lengths/speakers 的形状、类型、取值及默认音色归一化。上游的模型状态检查仍在；speed 是当前基础预设的原值 1。预测函数中 durations 的形状与有限性、缩放后溢出、预测帧上限以及与对齐帧数一致性（[第 45–55 行](https://huggingface.co/owensong/Inflect-Mini-v3/blob/fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6/core/runtimes/mini_singlepass_20261027.py#L45-L55)）依赖中间计算，不是请求有效性判断，未挪动或删除。后续工作不再是移动一行 `if`：可先在已限定单条且不允许补齐的条件下，隔离验证非打包 LSTM 与原路径在多个长度、音色上的数值与时钟一致性，再讨论其余打包位置和动态时长。此替换尚未验证，不以固定首句或跳过整个循环层求得导出成功。

同机复跑（若临时环境不存在，按[依赖说明](README.md)重建）：

```sh
T=/tmp/inflect-check-Kq6o3XWd; E=/tmp/inflect-export-biW26HBf; D=$(mktemp -d)
python3 tools/models/verify_inflect.py "$T/release" || exit 1
rc=0; PYTHONPATH="$E/deps" HF_HUB_OFFLINE=1 TORCH_FORCE_WEIGHTS_ONLY_LOAD=1 "$T/env/bin/python" -B tools/models/inflect_export/length_probe.py --speaker-preflight "$T/release" "$D/predictor.onnx" >"$D/log" 2>&1 || rc=$?
python3 - "$D" "$rc" <<'PY'
import sys
from pathlib import Path
p=Path(sys.argv[1]); s=(p/'log').read_text()
assert sys.argv[2]=='1' and s.count('exact speaker comparisons')==2 and s.count('rejected speaker')==5 and s.count('rejected both')==3
assert 'line 168, in forward' in s and 'zeros(): argument' in s and 'got FakeTensor' in s and not (p/'predictor.onnx').exists()
print('Both lengths and all six speakers/default matched; reproduced packed-LSTM capture failure.')
PY
```
