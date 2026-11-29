# nano-edge 独立设备验证

仅用于两种英语音色和可解析的「the + 颜色 + 名词 + is + 现在分词 + 句点」结构。发音读取对应地区的真实词典，按受限句法分配词性；不是上游通用分词、词性模型或未登录词预测的移植。音色取本地图包的实际行，不内置两句参考编号。默认路径按模型输出的帧数乘 300 得到实际采样长度，不读取抖动文件。按固定上游 `onnx_tts.py` 的约定，生成种子 0 的高斯白噪声，另用种子 1 生成独立高斯序列，傅里叶变换后仅保留 25 Hz 及以下频率，再逆变换成抖动输入。两者均为 `[1,L]` 的 float32。Java 与 NumPy 的随机生成器不同，分布和带宽契约相同，不承诺同种子逐样本相等。仅显式诊断参数保留旧测试的常数或文件输入。未向用户注册。

无测试数组的复验：将已校验的模型资源放入可调试应用 `files/nanoedge-runtime/`，不要创建 `jitter/`；执行 `adb shell am instrument -w -e class com.nekospeak.tts.engine.NanoEdgeDeviceTest "$PKG.test/androidx.test.runner.AndroidJUnitRunner"`。测试运行旧两句、新句 `The green bird is flying.` 和不支持的输入；下面是旧的逐张量诊断模式。

在仓库根目录准备本地固定资产（来源、版本和获取方法见 `tools/models/nanoedge_reference/README.md`）。以 `MODEL` 指向该目录，只向已安装的可调试应用复制测试文件，不打包权重：

```sh
python3 tools/models/verify_nanoedge.py --model-dir "$MODEL"
cp tools/models/nanoedge_reference/expected-jitter.json "$MODEL/"
python3 - "$MODEL" <<'PY'
import pathlib,sys,numpy as np
p=pathlib.Path(sys.argv[1])/'jitter';p.mkdir(exist_ok=True)
for n in (47400,54600):
    s=np.fft.rfft(np.random.default_rng(1).standard_normal(n));s[int(25*n/24000)+1:]=0
    np.fft.irfft(s,n).astype('<f4').tofile(p/f'{n}.f32le')
PY
# PKG 为实际 debug 包名；先安装相应应用与测试 APK。
tar -C "$MODEL" -cf - . | adb shell -T "run-as $PKG sh -c 'mkdir -p files/nanoedge && cd files/nanoedge && tar -xf -'"
adb shell am instrument -w -e class com.nekospeak.tts.engine.NanoEdgeReferenceParityTest "$PKG.test/androidx.test.runner.AndroidJUnitRunner"
```

独立模拟器 Android 进程对两句原文完成四项检查：零抖动拒绝且不交付音频，诊断抖动有效采样数量分别 47400 和 54600。不是系统朗读或应用菜单的测试。另行带张量探针运行时观察到退出 137；不能据此声称该 instrumentation 类已通过。当前参照条件和张量采样误差见主机结果文件。
