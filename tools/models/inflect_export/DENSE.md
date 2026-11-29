# 单条无填充序列：不打包 LSTM 的预测对照

仅对 `length_probe.py --dense` 的适配调用，宿主先执行原长度和音色校验，再在隔离进程临时将 `pack_padded_sequence` 与成对的 `pad_packed_sequence` 替换为传递普通张量。对于 batch=1、真实长度等于宽度的输入，原本没有可删除的填充或需要重排的样本；输出长度返回值在这些调用点均未被使用。原 LSTM 实例、权重、正反向、层数，以及 PyTorch 默认零初始状态不变。原版对照仍用打包路径。不是通用的混合长度批处理实现。

**实测比较。** 与[前项](SPEAKER.md)一致的两句：25 与 27 个音素，各用默认与全部 6 个音色。原版与适配版三组张量的形状必须完全相同；事先指定 float32 逐元素 `rtol=1e-5, atol=1e-5`，不是逐比特相等。14 组全部通过，另重复了两次 hope。记录的最大绝对差：`asr` 8.35e−7、`F0` 1.107e−4、`N` 1.91e−6（后两种尺度不同，F0 按相对和绝对容差组合判断）。hope 两句仍为 74、79 个 ASR 帧，基频/噪声为 148、158 帧。此前三项长度错误、五项音色错误均保留；另测一个 batch=2、不同有效长度的输入，原版与适配版均报只接受单条序列。

**动态导出仍失败，未进入 ONNX Runtime。** 以第二句和显式动态序列宽度导出，捕获越过了此前 LSTM 的初始状态错误。在[上游预测函数第 45 行](https://huggingface.co/owensong/Inflect-Mini-v3/blob/fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6/core/runtimes/mini_singlepass_20261027.py#L45)，`bool(torch.isfinite(durations).all())` 必须读取预测时长的值，于是报 `GuardOnDataDependentSymNode: Eq(u0, 1)`，退出 1。不是断言本次时长为非有限值：相同输入的普通运行成功。无预测图可供运行时执行，无导出波形或 Android 结果。

**下一步的取舍：** 这条窄路径值得保留，但继续逐行前置校验不合适。时长是推理所得，不能用输入校验或固定首句帧数代替。若继续，宜先单独验证到时长输出的子图能否动态运行，再由宿主实际检查有限性、溢出、帧数上限并对照舍入/对齐后的帧数；后半段要单独验证，任一部分通过都不是完整合成。

复跑：沿用[隔离依赖](README.md)及[主机参考包](../inflect_reference/README.md)，在仓库根执行：

```sh
T=/tmp/inflect-check-Kq6o3XWd; E=/tmp/inflect-export-biW26HBf; D=$(mktemp -d)
python3 tools/models/verify_inflect.py "$T/release" || exit 1
rc=0; PYTHONPATH="$E/deps" HF_HUB_OFFLINE=1 TORCH_FORCE_WEIGHTS_ONLY_LOAD=1 "$T/env/bin/python" -B tools/models/inflect_export/length_probe.py --dense "$T/release" "$D/predictor.onnx" >"$D/log" 2>&1 || rc=$?
python3 - "$D" "$rc" <<'PY'
import sys
from pathlib import Path
p=Path(sys.argv[1]);s=(p/'log').read_text()
assert sys.argv[2]=='1' and s.count('dense speaker comparisons')==2 and s.count('rejected speaker')==5 and s.count('rejected both')==3
assert 'batch of two rejected by both' in s and 'first mismatch' not in s
assert 'line 45, in tensor_body' in s and 'GuardOnDataDependentSymNode' in s and not (p/'predictor.onnx').exists()
print('Eager comparisons passed; failed during capture at predicted duration validation.')
PY
```
