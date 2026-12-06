# Reverb Android：Vulkan 可枚举，模型和解码器未运行

**结论：不能进行本次合成。** 没有提供获准使用的本地资产目录。项目缓存中选定的 Vulkan 路径按固定清单检查，首个缺件是 `model/executorch/vulkan/int4/reverb_vulkan_int4.pte`；两个 tokenizer 文件、预设音色及三个独立 codec 文件也都缺失。不能用设备能枚举 Vulkan 代替成功载入模型，更不能将语音编码当作音频。

**设备实测**（2026-11-28 02:45:16 UTC+8）：ADB 仅列 `emulator-5554`，设备为 `sdk_gphone64_x86_64`，API 36，芯片标识 `ranchu`，ABI `x86_64,arm64-v8a`，`ro.board.platform` 为空。Android 报告 Vulkan compute、level 1、版本整数 4206592；`vkjson` 枚举出的 Vulkan 设备为 `NVIDIA GeForce RTX 2050`，API 1.3.0。这里没有匹配 QNN v69/73/75/79/81 的 Qualcomm 芯片证据，不选 QNN；对 Vulkan 仅确认设备枚举，没有测 ExecuTorch 委托、算子兼容、显存或性能。[前序设备验证](../../../docs/refactor/implementation/android-check.md)已记录整包构建阻碍；本次不重复构建、安装或把它当作 Reverb 故障。

**权限与解除条件：** 按[已验收的固定版本、许可和本地布局](../../../app/src/androidTest/assets/engine_vectors/reverb/README.md)，Reverb 权重 CC BY-NC 4.0（须署名，商业使用需另获许可）；Higgs 解码器另受 Boson 社区许可及其引用的条款约束。任务未提供使用场景的授权记录或已获准的模型与解码器；这不是宣称所有本地研究都被禁止。未下载或分发权重，不请求接受许可。要继续，需先确认实际使用范围满足两组条款或取得相应授权，提供固定版完整资产，并在目标机上准备支持该 Vulkan 程序及 Higgs 编码格式的解码实现；参考权重不等于已可运行的 Android 解码器。当前没有实测编码、采样率、采样数或非静音结果。

**复查命令**（仓库根目录，只读）：

```sh
adb devices -l
adb -s emulator-5554 shell 'for k in ro.hardware ro.board.platform ro.soc.model ro.product.cpu.abilist ro.build.version.sdk; do echo "$k=$(getprop "$k")"; done'
adb -s emulator-5554 shell pm list features | awk '/vulkan/'
adb -s emulator-5554 shell cmd gpu vkjson | python3 -c 'import sys,json;print([(x["properties"]["deviceName"],x["properties"]["apiVersion"]) for x in json.load(sys.stdin)["devices"]])'
python3 tools/models/verify_reverb.py vulkan "${REVERB_MODEL_DIR:-.cache/model-integration/weights/reverb}"
```

本次设备查询退出 0；变量未设置，文件检查退出 1，报告 7 个 `missing`。该范围不意味着整台主机绝无资产。解除条件满足后，固定英语预设 `en_female_narrator`，分别输入 `The red door is open.` 和 `The blue window is closed.`，记录实际后端、校验通过的资产摘要、编码维度和值、解码后波形采样率、长度与有限/非静音检查，再核对听到的内容。两句均为待测，不是已取得的样音。
