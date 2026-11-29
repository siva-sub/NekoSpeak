# nano-edge：两句真实主机对照

**已执行三个推理阶段，但原用例的解码输出无效。** 使用[原版锁定用例](../../../app/src/androidTest/assets/engine_vectors/nanoedge/cases.json)与[发布者的三阶段参考入口](https://huggingface.co/drmhse/nano-edge-tts-standalone/blob/05a5440992f07bf80ebf74943141ee84c8939ed0/onnx_tts.py)，不替换或修改原用例。用审核过的[同一版前端](https://huggingface.co/drmhse/nano-edge-tts-standalone/blob/05a5440992f07bf80ebf74943141ee84c8939ed0/nano_frontend.py)处理原文：分词、词性标记、发音和分块从本地真实资产计算。复用已有 19 项校验；逐图数据由本地只读挂载的 CPU 推理程序记录，不导入下载目录的 `onnx_tts.py`。不打包模型、词典、音色、音频，不改应用。

| 输入 / 音色 | 输入编号数 / 音色行 | 编码时长总和 / 基频帧 | 原用例解码：有限值/总数 | 只换抖动的诊断运行：有限值/总数、均方根振幅 |
|---|---|---|---|---|
| The red kite is rising. / `af_heart` | 25 / 22 | 79 / 158 | 0 / 47400 | 47400 / 47400；0.04209261 |
| The blue kite is falling. / `bf_emma` | 27 / 24 | 91 / 182 | 0 / 54600 | 54600 / 54600；0.06716054 |

[原始测量](expected.json)保存音素、完整 ids/tags、音色行、各音素时长、张量形状、每张量等距 8 个采样点及均方根；形状和整数精确比对，浮点采用绝对误差 `1e-5`、相对误差 `1e-4`。前两图的输出全部有限。原用例的两路解码输入为常数 `noise=0.125, jitter=0`，第一处失败在第三张图输出；无效值没有强转成 PCM 或写成 WAV。只将 noise 换成种子 0 的白噪声，仍是 0 个有限值。反过来，**保持 noise 不变**，只将 jitter 换成参考入口的种子 1、25 Hz 低通抖动曲线，两句均得到有限非静音波形。[诊断对照](expected-jitter.json)不能当作原始用例通过。按参考程序约定写 WAV 后独立读取头：均为 24 kHz 单声道 16 位，帧数见表。这是对两个固定输入的最小已验证解除条件，不推断图内具体算子故障。日期 2026-11-28（UTC+8），未盲听或验证 Android。

## 独立复跑（Linux x86_64，仓库根目录）

需要可运行非特权 Bubblewrap 的主机与 `/usr/bin/python3`；实测 Python 3.14.10。拆分可写输出、只读 Python 环境、只读资产；沙箱不挂载主目录、不保留环境变量、无外网。资产准备阶段仅从固定版本取数据及指定前端源码，后者按已有清单验证后才在隔离环境执行。

```sh
set -e
MODEL=$(mktemp -d); ENVROOT=$(mktemp -d); OUT=$(mktemp -d)
base=https://huggingface.co/drmhse/nano-edge-tts-standalone/resolve/05a5440992f07bf80ebf74943141ee84c8939ed0
for n in $(python3 -c 'import json;print(*json.load(open("app/src/androidTest/assets/engine_vectors/nanoedge/assets.json")))'); do
  mkdir -p "$MODEL/$(dirname "$n")"; curl -fsSL --retry 2 "$base/$n" -o "$MODEL/$n"
done
uv venv --python /usr/bin/python3 "$ENVROOT/env"
uv pip install --python "$ENVROOT/env/bin/python" --only-binary :all: numpy==2.5.5 onnxruntime==1.30.0 safetensors==0.8.0
run() { bash tools/models/nanoedge_reference/sandbox.sh "$MODEL" "$ENVROOT/env" "$OUT" "$@"; }
# 原用例应先逐项匹配，再因音频无效退出 1；不要把任意错误都算作复现。
run || test "$?" = 1
# 只变 noise 仍无效；只变 jitter 可复现有效诊断波形。
run --diagnose noise || test "$?" = 1
run --diagnose jitter --wav-dir /out
```

原资产检查器先打印 `NOT MEASURED`，仅指它自己未运行推理；以随后的两句实测和进程退出状态为准。原例最终应输出 `Two fixed traces matched; decoder produced invalid audio.`，诊断正例应输出 `Two real CPU references matched.`。未输出这些文字不能计为复验成功。
