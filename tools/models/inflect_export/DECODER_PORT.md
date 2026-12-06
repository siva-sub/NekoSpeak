# 解码移植：桥接图已运行，声码器仍未导出

复用[上一实验](DECODE.md)两张固定图和四份主机混合 WAV 基线。在上一命令中添加 `--port-decoder`，指定新的输出目录。CPU ORT 1.18.0 实际执行声学双图和单份动态桥接图（opset 18），宿主保留输入有限性、音色、形状及输出帧时钟检查。桥接图实有 Add、Concat、Constant、Conv、ConvTranspose、Div、Gather、Gemm、InstanceNormalization、LeakyRelu、Mul、ReduceL2、Reshape、Resize、Shape、Slice、Unsqueeze。桥接无随机源。按相同声学输入分别运行桥接图与原生桥接，输出均为 `[1,512,2F]` 且有限。

|编号数/音色|F|最大绝对误差|逐元素 rtol=1e-4、atol=1e-5|
|---|---:|---:|---|
|27 hope|79|2.099e-5|通过|
|27 cassidy|96|4.387e-5|未通过|
|25 hope|74|3.005e-5|通过|
|25 cassidy|89|5.985e-5|通过|

最大绝对误差本身不能决定相对与绝对联合容差；未调宽阈值。第二组失败位置 `(0,152,157)` 的绝对误差 2.334e-5，相对误差 2.473e-4。需单独定位该处的层间数值差异，或用下游实际误差制定有依据的标准。

声码器尝试直接导出第一组（hope/79 帧），输入是**实际 ORT 桥接输出**、原风格与 ORT 基频，使用原音色变换及 PyTorch CPU 随机种子 42。上游声源使用 `torch.rand` 的初相与 `randn_like` 的噪声。真实捕获含 `aten::stft` 的 ComplexFloat 和 `aten::istft`，转换时抛 `RuntimeError: Unknown number type: complex`。该失败发生在导出，不是 ORT 拒绝执行。此次没有声码器图或 WAV，退出 4；四组基线分别是 24 kHz 单声道 47400/57600/44400/53400 点，**新路径没有**可比较的采样率、长度、静音或误差结果。

下一步应隔离正逆短时傅里叶变换，用成对实数表示实部和虚部，先验证窗口、边界与重叠相加；显式供给相同初相/噪声并对照音色变换，而不是假定不同运行时设同一随机种子就等价。未证明这是唯一阻碍，未测试 Android。复跑查新目录中的 `generator-failed.txt` 和 `bridge-mismatch-27-cassidy.txt`；此次日志 `/tmp/inflect-port-qyIO22Ae/log`，不分发图与权重。