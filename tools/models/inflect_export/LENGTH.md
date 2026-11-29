# 将长度校验放到图外：结果与复跑

基于同一 [CPU 参考包](../inflect_reference/README.md) 和 [ONNX 导出环境](README.md)。固定版 `predict_once` 第 27–34 行要求：单条二维 long 型音素序列；长度张量为 long 且形状为 `[1]`；长度在 1 到序列宽度内；单句不允许补齐，因此实际长度还必须等于序列宽度。实验按源文件 SHA-256 固定版本，将上述原语句复制到宿主入口，图内只移除对应三处 `if`。模型检查、音色校验、预测值与帧数保护原样保留。只编译内存中的副本，不写发布包。动态轴是序列宽度，导出请求范围 3–512，不是把第一次输入写成常量。

|原文（hope / base）|实际编号数（含首尾零）|原版、经宿主校验的适配版：asr / F0 / noise|
|---|---:|---|
|The left door is open.|25|`(1,512,74) / (1,148) / (1,148)`|
|The right window is closed.|27|`(1,512,79) / (1,158) / (1,158)`|

三组浮点张量对两句均逐元素相等（绝对和相对容差均为零）。第一句用 `len(ids)` 实测为 **25**，此前实验说明中手工数成 24；输入和输出未变。以第二句为例仅将长度改为 0、28，原版及适配版均报 `Invalid token lengths`；改为 26，两者均报不接受补齐。宿主校验是调用条件，不允许绕过。

**导出推进了一步，但没有得到图。** 使用第二句作示例，声明动态输入宽度；`torch.export` 不再停在长度校验，实际下一个错误在 [_speaker_ids 第 41 行](https://huggingface.co/owensong/Inflect-Mini-v3/blob/fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6/core/baseline/models/mini/code/inflect_kokoro_student27.py#L41)：`if ((speaker_ids < 0) | (speaker_ids >= count)).any()` 需要把张量值变成 Python 判断，报 `GuardOnDataDependentSymNode: Eq(u0, 1)`。仍在捕获阶段，未到 ONNX 翻译；没有可执行模型、导出波形或 Android 结果。下一次若前置音色校验，仍需保留拒绝越界的行为，且不能据此推断后面所有检查都可前置。

沿用上一实验的隔离依赖；下列命令从仓库根运行。若临时目录已清理，按上面两份说明重建后替换 T 和 E：

```sh
T=/tmp/inflect-check-Kq6o3XWd; E=/tmp/inflect-export-biW26HBf; D=$(mktemp -d)
python3 tools/models/verify_inflect.py "$T/release" || exit 1
rc=0; PYTHONPATH="$E/deps" HF_HUB_OFFLINE=1 TORCH_FORCE_WEIGHTS_ONLY_LOAD=1 "$T/env/bin/python" -B tools/models/inflect_export/length_probe.py "$T/release" "$D/predictor.onnx" >"$D/log" 2>&1 || rc=$?
python3 - "$D" "$rc" <<'PY'
import sys
from pathlib import Path
p=Path(sys.argv[1]); s=(p/'log').read_text()
assert sys.argv[2]=='1' and s.count('exact eager comparison')==2 and s.count('rejected both')==3
assert 'line 41, in _speaker_ids' in s and 'GuardOnDataDependentSymNode' in s
assert not (p/'predictor.onnx').exists()
print('Two exact comparisons, three matching rejections, no exported model.')
PY
```
