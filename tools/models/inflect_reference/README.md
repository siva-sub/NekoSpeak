# Inflect Mini v3：主机 CPU 实测，不是 Android 后端

[固定发布版本](https://huggingface.co/owensong/Inflect-Mini-v3/tree/fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6)。Linux x86_64，CPython 3.12.11、PyTorch 2.11.0+cpu；`hope / base / canonical`，随机种子 42。以下为本次运行新生成的 WAV，不是上游样音。两条正式入口命令退出 0，输出均为 24,000 Hz、单声道、16 位 PCM；音量范围是对 WAV 中的有符号采样独立统计，未测听辨正确率。

| 输入（自编测试句） | 采样数 | 最小/最大采样 | WAV SHA-256 |
|---|---:|---:|---|
| The left door is open. | 44400 | −10359 / 9013 | `5de46abce9dce9549dd12cedc801556846bbdad8db21a0fe0820582926c5a392` |
| The right window is closed. | 47400 | −11730 / 11295 | `d6af7ec5126aac234ddf58ab0dc08e851ee711ddbfbee591dd6e4aca34fd7a7e` |

**实际执行的组件。** 两条请求均回报 `delivery.selected=original`、`fallback_reason=null`、`enhancer=null`，分别回报 style index 22、24。另对同一固定版本 `core/synthesize.py --model mini` 用 Python `sys.setprofile` 记录第一句：`load_selected → baseline.load_runtime → native_mini_text_espeak.make_offline_misaki → native_mini_text.make_offline_misaki → native_mini_inference.load_export`；`torch.serialization.load` 的参数仅为 `core/baseline/models/mini/weights.pt`，随后 `selected_mini.synthesize_ids → mini_singlepass_20261027.synthesize_ids`。再次生成的第一句 WAV 摘要与表中一致。发布清单检查读取其他文件不等于推理加载其他权重。

## 复跑（不向仓库写入模型）

本机已就绪的 `T=/tmp/inflect-check-Kq6o3XWd`；可从第二段重跑，需新输出目录。其他机器先在仓库根运行：

```sh
set -eu
T=$(mktemp -d)
R="$T/release"
hf download owensong/Inflect-Mini-v3 --revision fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6 --local-dir "$R" --max-workers 12
python3 tools/models/verify_inflect.py "$R"
uv venv "$T/env" --python 3.12.11
uv pip install --python "$T/env/bin/python" --index https://download.pytorch.org/whl/cpu --default-index https://pypi.org/simple --index-strategy unsafe-best-match -f "$R/core/vendor" -r "$R/core/requirements.txt" 'torch==2.11.0+cpu'
```

只对已审阅的固定版本运行；本次核对了校验入口、speech 子进程目标、模型 `weights_only=True` 加载、离线前端与写新 WAV 的流程，不执行事件、克隆或增强入口。依赖安装与模型运行是两步；合成禁联网。

```sh
set -eu
R="$T/release"; OUT=$(mktemp -d); export OUT HF_HUB_OFFLINE=1 TORCH_FORCE_WEIGHTS_ONLY_LOAD=1
python3 tools/models/verify_inflect.py "$R"
for pair in 'door|The left door is open.' 'window|The right window is closed.'; do
  "$T/env/bin/python" -B "$R/run.py" speech --voice hope --device cpu --profile base --runtime canonical --seed 42 --subtype PCM_16 --text "${pair#*|}" --output "$OUT/${pair%%|*}.wav"
done
python3 - <<'PY'
import pathlib, os, wave, struct, hashlib
for p in sorted(pathlib.Path(os.environ['OUT']).glob('*.wav')):
    with wave.open(str(p)) as w:
        assert (w.getframerate(), w.getnchannels(), w.getsampwidth()) == (24000, 1, 2)
        n=w.getnframes(); a=struct.unpack(f'<{n}h',w.readframes(n)); assert min(a)<0<max(a)
        print(p.name,n,min(a),max(a),hashlib.sha256(p.read_bytes()).hexdigest())
PY
```

**移动端：不能直接加载这份发布包。** 当前[应用依赖](../../../app/build.gradle.kts#L114-L117)是 ONNX Runtime Android 1.18.0 与 LiteRT 2.2.0；[上游模型入口](https://huggingface.co/owensong/Inflect-Mini-v3/blob/fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6/core/baseline/models/mini/code/native_mini_inference.py)从 `torch.load(...,weights_only=True)` 恢复 Python 里构造的模型，权重不是可供上述运行时执行的图。固定发布树全部 583 个路径中，扩展名 `.onnx`、`.tflite`、`.pte` 的数量均为 0。另有实测经过的 Python Misaki/spaCy/eSpeak 前端，不能把现有旧引擎的音素编号当作等价。需要经审阅的移动导出及前端适配，以两句的音素、输出采样和听辨在设备上复核。没有对任何特定算子下“不可能导出”的结论；未改应用、未注册或分发权重。
