# Inflect：直接导出声学预测阶段的首个阻碍

目标为 ONNX opset 18，对应应用现用的 [ONNX Runtime Android 1.18.0](../../../app/build.gradle.kts#L114)。仅试固定 CPU `mini / hope / base / canonical` 的必经阶段：`tokens,lengths,speakers → predict_once → asr,F0,N`。不把 Python 文本前端、音色控制、后续桥接和声码器冒充已导出。

[已核实的软件包及主机参考](../inflect_reference/README.md)。实际传入“The left door is open.”经参考前端生成的 25 个编号（含两端零，按原日志中的编号列表复核）。同一模型、同一组三个张量在 PyTorch 原生执行中返回形状 `(1,512,74)`、`(1,148)`、`(1,148)`，因此不是缺模型或错误音色导致失败。

**实测：导出进程退出 1，未生成 ONNX 或外置权重。** 在 `torch.onnx.export(..., dynamo=True, opset_version=18)` 的第 1/3 步 `torch.export` 捕获计算图时，报 `GuardOnDataDependentSymNode: Could not guard on data-dependent expression Eq(u0, 1)`。发布版 [mini_singlepass_20261027.py 第31行](https://huggingface.co/owensong/Inflect-Mini-v3/blob/fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6/core/runtimes/mini_singlepass_20261027.py#L31) 将 `((lengths < 1) | (lengths > count)).any()` 的张量结果用于 Python `if`。即使这次输入的形状固定，导出器也不能据此确定输入**值**。尚未到 ONNX 算子翻译或 Android 执行阶段，不证明 ONNX 不支持比较算子，也不证明无法经重写导出。后续可在宿主保留完整入参校验，并从纯张量计算处再尝试；预测时长及帧数也随内容变化，不能为了导出而冻结首句帧数。两句经过同一有效图之前不算完整路径，本次两句均无导出模型波形。

## 复跑

从仓库根运行。`T` 使用上项的 Python 3.12.11、PyTorch 2.11.0+cpu 和固定发布树；若同机临时目录不存在，先按上项说明重建。导出依赖仅装入新临时目录，不修改参考环境。只对已审阅且摘要匹配的版本执行；输出位置须在发布树和仓库之外。

```sh
set -eu
T=/tmp/inflect-check-Kq6o3XWd; E=$(mktemp -d)
python3 tools/models/verify_inflect.py "$T/release"
uv pip install --python "$T/env/bin/python" --target "$E/deps" --no-deps onnx==1.23.2 onnxscript==0.7.2 onnx_ir==1.1.0 ml_dtypes==0.7.0 protobuf==7.36.2 typing_extensions==4.16.0
rc=0
PYTHONPATH="$E/deps" HF_HUB_OFFLINE=1 TORCH_FORCE_WEIGHTS_ONLY_LOAD=1 "$T/env/bin/python" -B tools/models/inflect_export/probe.py "$T/release" "$E/predictor.onnx" >"$E/export.log" 2>&1 || rc=$?
python3 - "$E" "$rc" <<'PY'
import sys
from pathlib import Path
p=Path(sys.argv[1]); log=(p/'export.log').read_text()
assert sys.argv[2]=='1' and 'GuardOnDataDependentSymNode' in log and 'line 31, in predict_once' in log
assert 'output shapes [(1, 512, 74), (1, 148), (1, 148)]' in log
assert not (p/'predictor.onnx').exists()
print('Reproduced capture failure; no exported model')
PY
```

本机原始日志在 `/tmp/inflect-export-biW26HBf/export.log`。仓库只保留探针和说明；没有注册后端、上传模型或改变应用入口。
