# Paradee 1.3：主机固定输入参考

[模型与接口说明](https://huggingface.co/sahilmahendrakar/Paradee-8M-v1.3/blob/b569f5efb789af5ba643a44af348427242ceb784/README.md)和[权重许可](https://huggingface.co/sahilmahendrakar/Paradee-8M-v1.3/blob/b569f5efb789af5ba643a44af348427242ceb784/LICENSE)均固定到 `b569f5efb789af5ba643a44af348427242ceb784`。只下载配置和单张 int8 图到临时目录，不执行模型仓库的 Python，不分发模型、字典、录音或 Android 实现。

从项目根目录执行。脚本在加载模型前校验两个文件的 SHA-256；音色、语言、词表和采样率取自已校验配置，不沿用 Kokoro 引擎的默认值。

```sh
set -e
d=$(mktemp -d); mkdir "$d/onnx"
base=https://huggingface.co/sahilmahendrakar/Paradee-8M-v1.3/resolve/b569f5efb789af5ba643a44af348427242ceb784
for n in config.json onnx/paradee_int8.onnx; do curl -fLsS "$base/$n" -o "$d/$n"; done
uv venv "$d/venv"
uv pip install --python "$d/venv/bin/python" --only-binary :all: numpy==2.5.5 onnxruntime==1.30.0 misaki==0.9.4 phonemizer-fork==3.3.2 espeakng-loader==0.2.4
"$d/venv/bin/python" tools/models/verify_paradee.py --model-dir "$d" --wav-dir "$d/wav"
```

实测环境：Linux x86_64，Python 3.14.10，工具版本如上（本机已有 NumPy、ONNX Runtime）；CPU 单线程，速度 1.0，ONNX Runtime 随机种子 42。英文只验证词义无歧义的单词加句点：读 Misaki 真实美音或英音词典，不经过完整句子的分词和词性标注。法语实际运行 Misaki 的 `EspeakG2P('fr-fr')`。每例从原文得到音素，再与[固定向量](cases.json)逐项比较音素、完整编号和音色索引；图输入两端为 0，编号总长须在 3–512 内。没有用预存编号替代前端运算。

| 文本 / 语言 | 音色索引 | 输入长度（含两端零） | 样本数 | 均方根振幅（一次实测） |
|---|---:|---:|---:|---:|
| Hello. / en-us | 0 | 8 | 27000 | 0.04123459 |
| Hello. / en-gb | 1 | 8 | 22200 | 0.06852136 |
| Stop. / en-us | 0 | 8 | 27000 | 0.03736930 |
| Bonjour. / fr-fr | 6 | 10 | 33000 | 0.04903371 |

同机用独立进程复跑两次，四行均一致。脚本要求单通道有限 float32 输出、采样数精确相等、均方根振幅不低于 `1e-5`。图只返回采样数组，不自带时钟；输出按配置写 WAV，独立读取四个文件头均为 24,000 Hz、单声道、每样本 2 字节。非静音不证明语义正确或自然，未做盲听或设备检查。本测试不代表这些语言的任意输入均能处理。

失败用例（单独执行，预期退出 1）：

```sh
"$d/venv/bin/python" tools/models/verify_paradee.py --model-dir "$(mktemp -d)"
python3 -c 'import json,sys; c=json.load(open("app/src/androidTest/assets/engine_vectors/paradee/cases.json"))[:1]; c[0]["text"]=""; json.dump(c,open(sys.argv[1],"w"))' "$d/blank.json"
"$d/venv/bin/python" tools/models/verify_paradee.py --model-dir "$d" --cases "$d/blank.json"
```

前者实测缺 `config.json`，后者明确报 `empty text`。两者都没有产生通过的样本。
