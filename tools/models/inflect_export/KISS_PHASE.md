# 图外 Kiss FFT 相位检查：旧反例通过，整组未通过

候选是 [Kiss FFT 131.1.0](https://github.com/mborgerding/kissfft/tree/8f47a67f595a6641c566087bf5277034be64f24d) 的单精度实数快速傅里叶变换，不是此前的卷积实现。[BSD-3-Clause 许可](https://github.com/mborgerding/kissfft/blob/8f47a67f595a6641c566087bf5277034be64f24d/LICENSES/BSD-3-Clause)允许再分发，需保留版权、条款及免责声明，不得擅用作者名背书。本机已用 NDK r27 的 aarch64-linux-android24-clang 交叉编译同一源码，file 识别为 Android 24 ARM64 共享库；数值检查只在主机运行。

种子 42，原生声源两句两音色。图外对反射填充后的数据按原 20 点 Hann 窗、步长 5 处理，Kiss FFT 求频谱，C `hypotf/atan2f` 求幅度、原始相位。不按周期折算；逐元素 rtol=1e-4、atol=1e-5 不变。上一候选只为找到原问题位置而重放，未参与新候选输出。

27/hope 的旧绕回点 `[0,4,0]`：原生 −3.14158750，旧卷积 +3.14159083，Kiss −3.14159107；非绕回点 `[0,3,632]`：原生 0.08058979，旧卷积 0.08056502，Kiss 0.08057947。两处新候选都在容差内。但同一组 `[0,3,7641]` 原生 0.41778806、Kiss 0.41768262，仍超差。

|编号数/音色|原始相位超差 / 总数|最大绝对差（弧度）|
|---|---:|---:|
|27 hope|30 / 104291|0.00028157|
|27 cassidy|37 / 126731|0.00058317|
|25 hope|24 / 97691|0.00034910|
|25 cassidy|24 / 117491|0.00043607|

四组幅度无超差，最大绝对差 2.385e-7。原相位是卷积的直接输入，不能只凭旧反例消失认定可替代。按约定止于主机频谱比较，未导出后段，无新 ORT 波形，无设备推理。此前[桥接图的单元素超差](DECODER_PORT.md)未改变。

复跑（参考环境按[原生基线](../inflect_reference/README.md)准备）：

```sh
D=$(mktemp -d); T=/tmp/inflect-check-Kq6o3XWd
set -e
git clone --depth 1 --branch 131.1.0 https://github.com/mborgerding/kissfft.git "$D/src"
test "$(git -C "$D/src" rev-parse HEAD)" = 8f47a67f595a6641c566087bf5277034be64f24d
cc -O2 -fPIC -shared -I"$D/src" tools/models/inflect_export/kiss_probe.c "$D/src/kiss_fft.c" "$D/src/kiss_fftr.c" -lm -o "$D/probe.so"
/opt/android-sdk/ndk/27.0.12077973/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android24-clang -O2 -fPIC -shared -I"$D/src" tools/models/inflect_export/kiss_probe.c "$D/src/kiss_fft.c" "$D/src/kiss_fftr.c" -lm -o "$D/android.so"
file "$D/android.so"
HF_HUB_OFFLINE=1 "$T/env/bin/python" -B tools/models/inflect_export/real_spectrum_probe.py "$T/release" --kiss "$D/probe.so"
```

预期主机探针退出 4。此次目录 `/tmp/inflect-kiss-RtQBb1w8`，未复制模型或第三方库至仓库。