# Inflect：主机参考实际使用 Intel oneMKL DFTI，不能把这个二进制直接搬到 Android ARM64

**实测，不是从构建选项推断。** 在原版两句两音色、种子 42 的参考合成中开启 `MKL_VERBOSE=1`。四组分别记录 `FFT(srfo20*9481)`、`*11521`、`*8881`、`*10681`；还有相应 `srbo20` 逆变换，`bScale:0.05`。这些是 Intel 库自身产生的 20 点单精度实数正逆变换调用。序列与声码器各组频谱帧数相符，不是仅凭全局日志中出现矩阵乘法判断。原始日志本机 `/tmp/inflect-native-x1jIJyMZ/log` 第 389/442、825/878、1255/1308、1679/1732 行。与之区分，`torch.__config__.show()` 报告 **Intel oneAPI Math Kernel Library 2024.2，20240605 build，Intel 64**，只能证明构建配置；同一 wheel 还带 MKL-DNN，但上述运行证据来自 MKL 的 FFT，而非神经网络卷积库。

**从输入到相位。** 单独对 27 项 hope 的真实调用包装 `torch.stft` 和 `torch.angle`（包装器只记录后调用原函数），实测输入 float32、`(n_fft,hop,win)=(20,5,20)`、窗与 `torch.hann_window(20)` 完全相同、频谱 complex64 `[1,11,9481]`、相位 float32 同形状。 [发布包频谱代码](https://huggingface.co/owensong/Inflect-Mini-v3/blob/fdefa06ed090ba0f3e1c5e455c492d2a0b9512e6/core/baseline/models/mini/code/kokoro/istftnet.py#L81-L101)的实际配置为 20 点周期 Hann 窗（float32）、步长 5、中心反射填充，未归一化的单边变换（11 频点），输出 complex64；幅度 `torch.abs`，相位 `torch.angle`。固定 PyTorch 2.11.0+cpu 源码[对分帧数据乘窗，再调用 `_fft_r2c`](https://github.com/pytorch/pytorch/blob/70d99e998b4955e0049d13a98d77ae1b14db1f45/aten/src/ATen/native/SpectralOps.cpp#L964-L978)，[MKL 后端调用 DftiComputeForward/Backward](https://github.com/pytorch/pytorch/blob/70d99e998b4955e0049d13a98d77ae1b14db1f45/aten/src/ATen/native/mkl/SpectralOps.cpp#L497-L504)。**相位并非 MKL 直接返回**：[CPU angle 内核](https://github.com/pytorch/pytorch/blob/70d99e998b4955e0049d13a98d77ae1b14db1f45/aten/src/ATen/native/cpu/UnaryOpsKernel.cpp#L206-L212)有标量和向量两个分支；未通过指令级跟踪确认某个具体元素走哪一支，也不知道闭源 MKL 内部该次使用哪个蝶形或运算顺序。不能凭同一 API 或都使用 atan2 就保证原始相位误差。

**原样复用的缺口。** 实测随参考 wheel 加载的 `libtorch_cpu.so` 是 x86-64 GNU/Linux ELF，而目标是 Android arm64-v8a，CPU 架构和系统 ABI 均不同。不能把这份库链接进 ARM64 应用。[Intel 2024 系统要求](https://www.intel.com/content/www/us/en/developer/articles/system-requirements/oneapi-math-kernel-library-system-requirements-2024.html)未列 Android ARM64 CPU 为支持目标。[Intel 许可 FAQ](https://www.intel.com/content/www/us/en/developer/articles/tool/onemkl-license-faq.html)说明按适用条款可免版税再分发；不等于获准取得或移植闭源内核源代码，实际发布须另查具体发行包条款。本次未分发。这里的直接阻碍是 ABI 与交付物，不是断言许可禁止 Android。即便移植开源 PyTorch 包装层，也没有因此得到相同的 Intel FFT 二进制与 x86 相位内核；换用后端是新的实现，不属于原样复用。没有可供本次运行的等同 Android 实现，因此不报告新的 ARM64 相位结果。此前[完整相位反例](../inflect_export/KISS_PHASE.md)仍适用，不能放宽阈值或按整圈折算。

**复跑。** 在仓库根使用[已验证参考环境](../inflect_reference/README.md)，运行以下命令。探针退出 4 是已知实数卷积相位不符，不表示原版 FFT 失败；该探针的卷积候选本身不调用 FFT。

```sh
T=/tmp/inflect-check-Kq6o3XWd; D=$(mktemp -d); P="$T/env/bin/python"
"$P" -c 'import torch,platform;print(torch.__version__,torch.version.git_version,platform.machine(),torch.__config__.show())'
file "$T/env/lib/python3.12/site-packages/torch/lib/libtorch_cpu.so"
rc=0; MKL_VERBOSE=1 HF_HUB_OFFLINE=1 TORCH_FORCE_WEIGHTS_ONLY_LOAD=1 "$P" -B tools/models/inflect_export/real_spectrum_probe.py "$T/release" >"$D/log" 2>&1 || rc=$?
python3 - "$D/log" "$rc" <<'PY'
import sys,re
from pathlib import Path
s=Path(sys.argv[1]).read_text();assert sys.argv[2]=='4'
for k in [9481,11521,8881,10681]:
 assert f'MKL_VERBOSE FFT(srfo20*{k},' in s and f'MKL_VERBOSE FFT(srbo20:{k}:' in s
print('Verified four native forward/inverse FFT pairs.')
PY
```

**维护代价与建议。** 不建议把 x86 模拟器或整份桌面 PyTorch 当作手机声码器依赖。若继续，先固定四组原始窗口和复数输出，分别量化 FFT 舍入、相位内核的贡献，再决定是否维护 ARM64 专用实现。每次更新编译器、数学库、CPU 特性或模型都须在设备上重新验证完整相位，不能仅修复已知位置。没有使用设备，没有应用改动或分发权重。