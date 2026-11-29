package com.nekospeak.tts.engine.reverb

import android.content.Context
import android.os.Build
import com.nekospeak.tts.data.VoiceDefinitions
import com.nekospeak.tts.engine.*
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * Fixed, APK-signed ARM64 renderer. Model downloads are data; no user strings pass through a shell.
 */
class ReverbEngine(private val ctx: Context) : TtsEngine {
    private val renderer = File(ctx.applicationInfo.nativeLibraryDir, "libreverb_render.so")
    private val model = File(ctx.filesDir, "reverb_q8/reverb-tts-q8_0.gguf")
    @Volatile private var process: Process? = null
    @Volatile private var stopped = false

    override suspend fun initialize() = isInitialized()

    override fun isInitialized() =
        Build.VERSION.SDK_INT >= 28 && renderer.canExecute() && model.length() == 875481472L

    override fun getVoices() =
        VoiceDefinitions.getVoicesForModel("reverb_q8").map { it.id } +
            com.nekospeak.tts.data.NativeCloneVoices.ids(ctx, "reverb_q8")

    override fun getSampleRate() = 24000

    override fun stop() {
        stopped = true
        process?.destroyForcibly()
    }

    override fun release() = stop()

    override suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink) {
        require(isInitialized())
        stopped = false
        val id = request.voice ?: "reverb:en_female_narrator"
        require(id in getVoices())
        val preset = id.substringAfter(':')
        val lang = preset.substringBefore('_')
        val ref = com.nekospeak.tts.data.NativeCloneVoices.reference(ctx, id)
        fun cancelled() = stopped || sink.isCancelled() || request.isCancelled()
        for (sentence in request.text.trim().split(Regex("""(?<=[.!?])\s+"""))) {
            var rest = sentence
            while (rest.isNotBlank()) {
                if (cancelled()) return
                val i =
                    if (rest.length <= 240) rest.length
                    else rest.lastIndexOf(' ', 240).takeIf { it > 0 } ?: 240
                val text = rest.take(i)
                rest = rest.drop(i).trimStart()
                val wave = File.createTempFile("reverb-", ".wav", ctx.cacheDir)
                try {
                    val pb =
                        ProcessBuilder(
                            renderer.path,
                            "--task",
                            if (ref == null) "tts" else "clon",
                            "--family",
                            "reverb",
                            "--backend",
                            "cpu",
                            "--model",
                            model.path,
                            *(if (ref == null) arrayOf("--request-option", "voice_id=$preset")
                            else
                                arrayOf(
                                    "--voice-ref",
                                    ref.first.path,
                                    "--request-option",
                                    "reference_text=${ref.second}",
                                )),
                            "--request-option",
                            "language=$lang",
                            "--request-option",
                            "speed=${request.speed.coerceIn(.65f,1.6f)}",
                            "--out",
                            wave.path,
                            "--text",
                            " $text", // Never let spoken text look like a separate CLI option.
                        )
                    pb.directory(ctx.cacheDir)
                    pb.redirectErrorStream(true)
                    pb.redirectOutput(File("/dev/null"))
                    val p = pb.start()
                    process = p
                    val deadline = android.os.SystemClock.elapsedRealtime() + 120_000
                    while (!p.waitFor(100, TimeUnit.MILLISECONDS)) {
                        if (cancelled()) return
                        check(android.os.SystemClock.elapsedRealtime() < deadline) {
                            "Reverb timed out"
                        }
                    }
                    if (cancelled()) return
                    check(p.exitValue() == 0) { "Reverb renderer exited ${p.exitValue()}" }
                    RandomAccessFile(wave, "r").use { f ->
                        fun four() =
                            ByteArray(4).also { f.readFully(it) }.toString(Charsets.US_ASCII)
                        fun u32() = Integer.reverseBytes(f.readInt())
                        fun u16() = java.lang.Short.reverseBytes(f.readShort()).toInt() and 65535
                        require(four() == "RIFF")
                        u32()
                        require(four() == "WAVE")
                        var fmt = false
                        var sent = false
                        while (f.filePointer + 8 <= f.length()) {
                            val kind = four()
                            val size = u32()
                            val end = f.filePointer + size
                            require(size >= 0 && end <= f.length())
                            when (kind) {
                                "fmt " -> {
                                    require(
                                        size >= 16 && u16() == 1 && u16() == 1 && u32() == 24000,
                                    )
                                    u32()
                                    u16()
                                    require(u16() == 16)
                                    fmt = true
                                }
                                "data" -> {
                                    require(fmt && size > 0 && size % 2 == 0)
                                    while (f.filePointer < end) {
                                        if (cancelled()) return
                                        val byteCount = minOf(8192L, end - f.filePointer).toInt()
                                        val bytes = ByteArray(byteCount)
                                        f.readFully(bytes)
                                        val shorts =
                                            java.nio.ByteBuffer.wrap(bytes)
                                                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
                                                .asShortBuffer()
                                        val pcm =
                                            FloatArray(shorts.remaining()) { shorts.get() / 32768f }
                                        if (!sink.onAudioAvailable(pcm)) return
                                    }
                                    sent = true
                                }
                            }
                            f.seek(end + (size and 1))
                        }
                        check(sent)
                    }
                } finally {
                    process?.destroyForcibly()
                    process = null
                    wave.delete()
                }
            }
        }
    }
}
