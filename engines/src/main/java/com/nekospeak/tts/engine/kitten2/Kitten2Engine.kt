package com.nekospeak.tts.engine.kitten2

import ai.onnxruntime.OnnxTensor
import android.content.Context
import com.nekospeak.tts.engine.*
import java.io.File
import java.nio.*
import java.util.zip.ZipFile
import org.json.JSONObject
import kotlin.math.roundToInt

/** KittenTTS 2 English. Nano and Mini have their own graph, vocabulary and NPZ bank. */
class Kitten2Engine(context: Context, private val sessions: OnnxSessions, modelId: String, private val threads: Int = 4) : TtsEngine {
    private val nano = when (modelId) { "kitten2_nano_en" -> true; "kitten2_mini_en" -> false; else -> error("Unknown Kitten 2 release") }
    private val dir = File(context.filesDir, if (nano) "kitten2nano" else "kitten2")
    private val frontend = Phonemizer(context)
    private lateinit var vocab: JSONObject
    private var voices = emptyList<String>()
    private var lease: SessionLease? = null
    @Volatile private var stopped = false

    override suspend fun initialize(): Boolean {
        if (isInitialized()) return true
        val config = JSONObject(File(dir, "config.json").readText())
        require(config.getInt("sample_rate") == 24000 && config.getString("type") == "KITTEN2_TINY")
        require(config.getString("family") == if (nano) "nano" else "mini")
        require(config.getString("phonemizer") == if (nano) "v1" else "v2")
        vocab = JSONObject(File(dir, "vocab.json").readText())
        val bank = config.getJSONObject("voices").getJSONArray("en")
        voices = List(bank.length()) { "kitten2:en:" + bank.getJSONObject(it).getString("key") }
        ZipFile(File(dir, "voices_en.npz")).use { z -> require(voices.all { z.getEntry(it.substringAfterLast(':') + ".npy") != null }) }
        frontend.load()
        lease = sessions.acquire(File(dir, if (nano) "kitten_tts_2_nano_en.onnx" else "kitten_tts_2_mini_int4.onnx"), threads.coerceIn(1,minOf(4, Runtime.getRuntime().availableProcessors().coerceAtLeast(1))))
        return true
    }

    private fun style(voice: String, row: Int): FloatArray = ZipFile(File(dir, "voices_en.npz")).use { zip ->
        val entry = requireNotNull(zip.getEntry(voice.substringAfterLast(':') + ".npy"))
        require(entry.size in 522240L..523264L)
        zip.getInputStream(entry).use { stream ->
            val input = java.io.DataInputStream(stream)
            val prefix = ByteArray(10).also(input::readFully)
            require(prefix[0] == 0x93.toByte() && String(prefix,1,5,Charsets.US_ASCII) == "NUMPY" && prefix[6] == 1.toByte())
            val length = (prefix[8].toInt() and 255) or ((prefix[9].toInt() and 255) shl 8)
            require(length in 1..1024 && entry.size == 10L + length + 510 * 256 * 4)
            val header = String(ByteArray(length).also(input::readFully), Charsets.US_ASCII)
            require(listOf("<f4", "False", "(510, 256)").all(header::contains))
            var left = row * 1024
            while (left > 0) { val count = input.skipBytes(left); check(count > 0); left -= count }
            val floats = ByteBuffer.wrap(ByteArray(1024).also(input::readFully)).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            FloatArray(256).also { floats.get(it) }
        }
    }

    override suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink) {
        val session = checkNotNull(lease).session
        val speaker = request.voice ?: voices.first()
        require(speaker in voices && request.speed.isFinite() && request.speed > 0f)
        stopped = false
        fun cancelled() = stopped || sink.isCancelled() || request.isCancelled()
        if (cancelled()) return
        val chunks = KittenEnglish.chunks(request.text) { KittenEnglish.fold(frontend.phonemize(it, "en-us"), mini = !nano) }
        for ((i, part) in chunks.withIndex()) {
            if (cancelled()) return
            val ids = part.mapNotNull { ch -> when {
                vocab.has(ch.toString()) -> vocab.getLong(ch.toString())
                ch in "()" -> vocab.getLong(",")
                else -> null
            } }
            require(ids.isNotEmpty())
            val tokens = (listOf(0L) + ids + listOf(10L, 0L)).toLongArray()
            val env = sessions.getEnvironment()
            OnnxTensor.createTensor(env, LongBuffer.wrap(tokens), longArrayOf(1, tokens.size.toLong())).use { text ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(style(speaker, minOf(tokens.lastIndex, 509))), longArrayOf(1,256)).use { style ->
                    OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(request.speed)), longArrayOf(1)).use { speed ->
                        session.run(mapOf("input_ids" to text, "style" to style, "speed" to speed)).use { outputs ->
                            val wav = outputs.get("waveform").get().value as FloatArray
                            val dur = outputs.get("durations").get().value as LongArray
                            require(wav.isNotEmpty() && wav.all(Float::isFinite) && dur.size == tokens.size && dur.all { it >= 0 })
                            val frame = (wav.size.toDouble() / dur.sum().coerceAtLeast(1)).roundToInt().coerceAtLeast(1)
                            val lead = if (i == 0) 0 else (dur.first().toInt()-1).coerceAtLeast(0)*frame
                            val trail = (dur.last().toInt()-1).coerceAtLeast(0)*frame
                            val audio = if (lead + trail + frame < wav.size) wav.copyOfRange(lead, wav.size-trail) else wav
                            for (n in audio.indices) audio[n] = audio[n].coerceIn(-1f,1f)
                            val fade = minOf(120, audio.size / 8)
                            for (n in 0 until fade) { val gain = n.toFloat() / (fade-1).coerceAtLeast(1); audio[n] *= gain; audio[audio.lastIndex-n] *= gain }
                            if (cancelled() || (i > 0 && !sink.onAudioAvailable(FloatArray(3600))) || !sink.onAudioAvailable(audio)) return
                        }
                    }
                }
            }
        }
    }
    override fun getSampleRate() = 24000
    override fun getVoices() = voices
    override fun stop() { stopped = true }
    override fun isInitialized() = lease != null
    override fun release() { lease?.close(); lease = null }
}
