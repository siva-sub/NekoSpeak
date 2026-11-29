# 模型识别重构前的对照样本

**比较范围：**主机可以分开验证“工厂走哪个构造分支”和“已有采样怎样交给回调”。两者之间的真实模型加载和文本推理须另用 Android 验证；不要把两个主机检查拼成一次真实朗读。

**取样版本：**`fix/all-github-issues`，HEAD `7da75c4c59460899bfca935feb4dd36d20c7d239`，不是干净检出。在新增本页前，`git status --porcelain=v1 -uall | cut -c1-2 | sort | uniq -c` 显示 37 个 `??`、4 个 ` A`、1 个 ` D`、29 个 ` M`；20 个未跟踪文件在 `app/src` 下。`git diff --binary HEAD -- app/src | sha256sum` 的跟踪差异指纹为 `83c312a98b026818d4e453e00d3557c32cdf3e136b4106ae01bd8511c4574e2b`。该指纹不含未跟踪内容。[原工厂](../../../service/src/main/java/com/nekospeak/tts/engine/EngineFactory.kt) SHA-256 `faf83b6ccb41ea5864f4a2498ff5f1b342fab9951bf2ad556bbc4fcd03bf8f1d`；[音色规则](../../../data/src/main/java/com/nekospeak/tts/data/SpeechModelDefaults.kt)（未跟踪）`c5842eb39bdcc18cc06a181bc3055dfcc0f248f6012ebc9753ab000930bbf464`；[偏好](../../../data/src/main/java/com/nekospeak/tts/data/PrefsManager.kt) `770c0055cfc70a1f521da54ef62f90e94182d24b9b39a182d44b958236d15e59`。

## 同一输入应得到什么

以下是原工厂的构造分支观察。偏好替身保存内存字符串、不做归一化；第二列是**读出**的值，不是模拟旧存储键。第四列为构造返回后再读取的值。`—` 表示不传显式 ID。

|显式 ID|偏好读值|构造分支（Piper 附传入音色）|随后读值|
|---|---|---|---|
|—|kokoro_v1.0|KokoroEngine|kokoro_v1.0|
|—|pocket_v1|PocketTtsEngine|pocket_v1|
|piper_en_US-lessac-medium|pocket_v1|PiperEngine:en_US-lessac-medium|pocket_v1|
|—|OMNIVOICE_old|KokoroEngine|kokoro_v1.0|
|unknown_v9|pocket_v1|KokoroEngine|pocket_v1|
|kitten_nano|kokoro_v1.0|KokoroEngine|kokoro_v1.0|
|piper|kokoro_v1.0|PiperEngine:piper|kokoro_v1.0|

[生产输出管线](../../../service/src/main/java/com/nekospeak/tts/engine/SynthesisCallbackPipeline.kt)单独输入 `[-1,0,1]`，22,050 Hz，关闭归一化，接收缓冲 4 字节。应报 `start(22050,2,1)`，再依次收到十六进制 `01800000`、`ff7f`；随后正常结束只报一次 `done`。另一例在同样两块之后 `stop`，再送 `[1]` 返回 false，并且只报 `error`，不报 `done`。未开始就结束的空管线只报 `start`、`done`。各项字符、回调次序、字节和布尔值**零容差**；不比较耗时。此处的 2 是 Android 的 16 位 PCM 编码常量。

## 复跑（仓库根目录）

下段是可直接执行的 Python；临时目录放编译产物，未复制工厂或管线逻辑。只替换 Android 环境、偏好存储和模型构造目标；用动态代理记录回调。改动后若工厂依赖新识别文件，把新增的生产 Kotlin 源文件作为脚本参数，不能补写同名识别替身。用 `python3 -c 'import pathlib,sys;exec(pathlib.Path(sys.argv.pop(1)).read_text().split("```python\n",1)[1].split("```",1)[0])' docs/refactor/implementation/before.md` 运行；断言失败即非零退出。

```python
import subprocess as sp, sys
from pathlib import Path
from tempfile import TemporaryDirectory
lib, = Path.home().glob('.gradle/wrapper/dists/gradle-8.11.1-bin/*/*/lib')
cp = f'{lib}/kotlin-stdlib-2.0.20.jar:/opt/android-sdk/platforms/android-35/android.jar'
src = Path('app/src/main/java/com/nekospeak/tts/engine')
with TemporaryDirectory() as tmp:
    d = Path(tmp)
    def put(name, text): (d / (name + '.kt')).write_text(text)
    put('Context', 'package android.content; class Context')
    put('Log', 'package android.util; object Log { fun i(vararg x:Any?)=0; fun w(vararg x:Any?)=0; fun e(vararg x:Any?)=0 }')
    put('Prefs', '''package com.nekospeak.tts.data
class PrefsManager(c: android.content.Context) { companion object { var stored="" }; var currentModel:String get()=stored; set(v){stored=v} }''')
    for sub, name in [('', 'KokoroEngine'), ('.pocket','PocketTtsEngine'), ('.supertonic','SupertonicEngine'), ('.moss','MossNanoEngine'), ('.piper','PiperEngine')]:
        extra = ',val voice:String' if sub == '.piper' else ''
        put(name, f'package com.nekospeak.tts.engine{sub}; import com.nekospeak.tts.engine.*; class {name}(c:android.content.Context{extra}): TtsEngine by unused')
    put('Check', '''package com.nekospeak.tts.engine
import java.lang.reflect.Proxy
import android.speech.tts.SynthesisCallback
import com.nekospeak.tts.data.PrefsManager
inline fun <reified T> proxy(noinline f:(String,Array<out Any?>)->Any?):T = Proxy.newProxyInstance(T::class.java.classLoader,arrayOf(T::class.java)){_,m,a -> f(m.name,a ?: emptyArray()) } as T
val unused:TtsEngine = proxy { n, _ -> error(n) }
fun main(){
 val k="kokoro_v1.0"; val p="pocket_v1"
 for ((id, pref, want, after) in listOf(listOf(null,k,"KokoroEngine",k),listOf(null,p,"PocketTtsEngine",p),listOf("piper_en_US-lessac-medium",p,"PiperEngine:en_US-lessac-medium",p),listOf(null,"OMNIVOICE_old","KokoroEngine",k),listOf("unknown_v9",p,"KokoroEngine",p),listOf("kitten_nano",k,"KokoroEngine",k),listOf("piper",k,"PiperEngine:piper",k))){
  PrefsManager.stored=pref!!; val e=EngineFactory.createEngine(android.content.Context(),id)
  val got=e.javaClass.simpleName + if(e is com.nekospeak.tts.engine.piper.PiperEngine) ":${e.voice}" else ""
  println("$id / $pref -> $got / ${PrefsManager.stored}"); check(got==want && PrefsManager.stored==after)
 }
 for (mode in listOf("normal","stop","empty")){
  val events=mutableListOf<String>(); val cb:SynthesisCallback=proxy { n,a -> when(n){
   "getMaxBufferSize" -> 4
   "start" -> {events += "start:${a.joinToString() }"; 0}
   "audioAvailable" -> { val b=a[0] as ByteArray; val i=a[1] as Int; events += b.sliceArray(i until i+(a[2] as Int)).joinToString(""){"%02x".format(it)}; 0 }
   "error","done" -> {events += n; 0}; else -> error(n) } }
  val pipe=SynthesisCallbackPipeline(cb,22050,false)
  if(mode!="empty"){pipe.start();check(pipe.onAudioAvailable(floatArrayOf(-1f,0f,1f)))}
  if(mode=="stop"){pipe.stop(); check(!pipe.onAudioAvailable(floatArrayOf(1f)))}; pipe.done()
  val want=listOf("start:22050, 2, 1") + (if(mode=="empty") emptyList() else listOf("01800000","ff7f")) + (if(mode=="stop") "error" else "done")
  println("$mode: $events"); check(events==want)
 }
}''')
    sp.run(['java','-cp',f'{lib}/*','org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-nowarn','-no-stdlib','-no-reflect','-classpath',cp,'-d',str(d),*[str(src/x) for x in ('EngineFactory.kt','TtsEngine.kt','SynthesisCallbackPipeline.kt')],*map(str,d.glob('*.kt')),*sys.argv[1:]],check=True)
    sp.run(['java','-cp',f'{d}:{cp}','com.nekospeak.tts.engine.CheckKt'],check=True)
```

**改前实测：**上述命令退出 0，打印表中全部 7 行以及 `normal: [start:22050, 2, 1, 01800000, ff7f, done]`、`stop: [start:22050, 2, 1, 01800000, ff7f, error]`、`empty: [start:22050, 2, 1, done]`，10 组断言均通过。主机运行未实例化生产模型，未发出声音。

## 设备对照：未测，不得作为发布通过

`adb devices -l` 取样时只有表头。先按[移动端约定](../mobile-contract.md)在同一设备、相同模型资产和同一客户端对**改前 APK**取样，再对改后 APK 复跑。固定文本 `The left door is open.`、语速 `1.0`，各测一次已安装的 `kokoro_v1.0`/`af_heart` 和 `piper_en_US-lessac-medium`/`en_US-lessac-medium`。分别保存实际引擎类、打开的模型和音色、采样率、声道、字节数与终态。引擎、资产、音色、格式和终态须一致；随机模型不拿主机模拟字节做音质真值。另以 `"   "`、首块后停止、缺首选模型但安装备用 Piper 分别补验服务回调，并从原始 `current_model=misaki` 重启核实归一化与存储键。未测前不填入采样数、波形容差或宣称能播放；备用时记录真正输出的引擎而非设置页名称。

已独立复跑的 [Kokoro 前端和 Matcha 主机参考数据](../behavior.md#L5-L45)继续使用原命令、种子和结论；Matcha 不是旧工厂实际选中模型，不能充当端到端对照。
