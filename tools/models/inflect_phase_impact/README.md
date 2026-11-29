# 只替换声源原始相位：四个主机波形对照

同一原生生成器重放两次，同一组 hidden/style/F0、种子 42、生成器入口 CPU 随机状态和音色参数。逐元素确认两次送入频谱变换的声源、原生幅度及原生相位完全相等。第二次只改返回的相位；丢弃 Kiss 幅度，保留原生逆变换及其余解码步骤。不做时移、对齐、增益修正、裁剪或 PCM 量化。信噪比为 `10 log10(sum(ref²) / sum((alt-ref)²))`，在 float64 中计算。

|句子 / 音色|原相位超差数|采样数（两路相同，全部有限）|波形最大绝对误差|信噪比 dB|
|---|---:|---:|---:|---:|
|The right window is closed. / hope|30|47400|1.7732382e-6|110.331|
|The right window is closed. / cassidy|37|57600|3.0994415e-6|106.800|
|The left door is open. / hope|24|44400|1.7732382e-6|109.897|
|The left door is open. / cassidy|24|53400|3.2186508e-6|106.309|

**复跑**：按[原生环境](../inflect_reference/README.md)准备 T，按[前序频谱检查](../inflect_export/KISS_PHASE.md)构建同一版本的候选共享库。仓库根目录执行以下命令；发行包只读、关闭网络，给 eSpeak 单独的临时目录。本次退出 0 表示完成比较，脚本同时要求四组相位超差数重现，并不表示相位门槛通过。

```sh
T=/tmp/inflect-check-Kq6o3XWd
K=/tmp/inflect-kiss-RtQBb1w8/probe.so
bwrap --ro-bind / / --dev /dev --proc /proc --tmpfs /var/tmp --setenv TMPDIR /var/tmp --unshare-net --setenv HF_HUB_OFFLINE 1 --setenv OMP_NUM_THREADS 1 --setenv MKL_NUM_THREADS 1 "$T/env/bin/python" -B tools/models/inflect_phase_impact/run.py "$T/release" "$K"
```

四组均产生小而非零的最终波形差异；不改变前序原始相位容差，不推断听感、其他输入、后端或 Android 支持。没有设备操作、权重分发或应用注册变更。
