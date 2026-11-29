package com.nekospeak.tts.engine.indic

import ai.onnxruntime.OnnxTensor
import android.content.Context
import com.nekospeak.tts.data.SpeechModelIdentity
import com.nekospeak.tts.engine.*
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.text.Normalizer
import kotlin.math.*
import org.json.JSONObject
import org.jtransforms.fft.DoubleFFT_1D

/** Native-script Matcha + four Euler steps + Vocos. See bundled indic-tiny notices. */
class IndicTinyEngine(context: Context, private val sessions: OnnxSessions, modelId: String) :
    TtsEngine {
    private val lang = modelId.substringAfterLast('_')
    private val dir = File(context.filesDir, modelId)
    private val leases = mutableListOf<SessionLease>()
    private lateinit var cfg: JSONObject
    private lateinit var symbols: Map<String, Long>
    private val fft = DoubleFFT_1D(1024)
    private val window = DoubleArray(1024) { 0.5 - 0.5 * cos(2 * PI * it / 1024) }
    @Volatile private var stopped = false

    init {
        require(modelId in SpeechModelIdentity.indicModels)
    }

    override suspend fun initialize(): Boolean {
        if (isInitialized()) return true
        cfg = JSONObject(File(dir, "config.json").readText())
        val manifest = JSONObject(File(dir, "onnx_manifest.json").readText())
        require(cfg.getString("language") == lang && cfg.getInt("sample_rate") == 24000)
        require(
            manifest.getString("format") == "indic-tiny-tts-onnx/1" &&
                manifest.getInt("frame_multiple") == 2,
        )
        val head = cfg.getJSONObject("vocoder").getJSONObject("head")
        require(
            head.getInt("n_fft") == 1024 &&
                head.getInt("hop_length") == 256 &&
                head.getString("padding") == "center",
        )
        val vocab = cfg.getJSONObject("vocab")
        require(vocab.getString("mode") == "chr" && vocab.getBoolean("add_blank"))
        val syms = vocab.getJSONArray("symbols")
        symbols = (0 until syms.length()).associate { syms.getString(it) to it.toLong() }
        try {
            for (graph in listOf("text_encoder", "flow_decoder", "vocoder")) leases +=
                sessions.acquire(
                    File(dir, "$graph.onnx"),
                    Runtime.getRuntime().availableProcessors().coerceIn(1, 4),
                )
        } catch (t: Throwable) {
            release()
            throw t
        }
        return true
    }

    override fun getSampleRate() = 24000

    override fun getVoices() = listOf("indic:$lang:female", "indic:$lang:male")

    override fun stop() {
        stopped = true
    }

    override fun isInitialized() = leases.size == 3

    override fun release() {
        stop()
        leases.asReversed().forEach { it.close() }
        leases.clear()
    }

    private fun longs(values: LongArray, vararg dims: Long) =
        OnnxTensor.createTensor(sessions.getEnvironment(), LongBuffer.wrap(values), dims)

    private fun floats(values: FloatArray, vararg dims: Long) =
        OnnxTensor.createTensor(sessions.getEnvironment(), FloatBuffer.wrap(values), dims)

    private fun run(
        index: Int,
        inputs: Map<String, OnnxTensor>,
        vararg outputs: String,
    ): List<FloatArray> {
        try {
            return leases[index].session.run(inputs).use { result ->
                outputs.map { name ->
                    val buf = (result.get(name).get() as OnnxTensor).floatBuffer
                    FloatArray(buf.remaining()).also(buf::get)
                }
            }
        } finally {
            inputs.values.forEach { it.close() }
        }
    }

    override suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink) {
        check(isInitialized())
        stopped = false
        val voice = request.voice ?: getVoices().first()
        require(voice in getVoices())
        val speaker = cfg.getJSONObject("voices").getString(voice.substringAfterLast(':'))
        val settings = cfg.getJSONObject("synthesis")
        val ids = cfg.getJSONObject("ids")
        val scale =
            settings.getJSONObject("length_scale").optDouble(speaker, 1.0).toFloat() /
                request.speed.coerceIn(.25f, 4f)
        require(scale.isFinite() && scale > 0)
        fun cancelled() = stopped || sink.isCancelled() || request.isCancelled()
        val text =
            Normalizer.normalize(request.text, Normalizer.Form.NFC)
                .replace(Regex("[\u200B-\u200D\uFEFF]"), "")
                .trim()
        var emitted = false
        for (sentence in text.split(Regex("""(?<=[.!?।])\s+"""))) {
            var rest = sentence.trim()
            while (rest.isNotEmpty()) {
                if (cancelled()) return
                val cut =
                    if (rest.length <= 200) rest.length
                    else rest.lastIndexOf(' ', 200).takeIf { it > 0 } ?: 200
                val part = rest.take(cut)
                rest = rest.drop(cut).trimStart()
                val chars =
                    part
                        .map { c ->
                            when {
                                symbols.containsKey("c:$c") -> c
                                c == '।' -> '.'
                                else -> ' '
                            }
                        }
                        .joinToString("")
                        .trim()
                        .replace(Regex("""\s+"""), " ")
                if (!chars.any { it.isLetter() }) continue
                val tokens = LongArray(chars.length * 2 + 1)
                chars.forEachIndexed { j, c -> tokens[2 * j + 1] = symbols["c:$c"] ?: 1L }
                val scalar = { v: Long -> longs(longArrayOf(v), 1) }
                val (mu, logw, cond) =
                    run(
                        0,
                        mapOf(
                            "tokens" to longs(tokens, 1, tokens.size.toLong()),
                            "token_lengths" to scalar(tokens.size.toLong()),
                            "language" to scalar(ids.getLong("language")),
                            "speaker" to scalar(ids.getJSONObject("speakers").getLong(speaker)),
                            "style" to
                                scalar(
                                    ids.getJSONObject("styles")
                                        .getLong(settings.getString("style")),
                                ),
                        ),
                        "mu_x",
                        "logw",
                        "cond",
                    )
                require(
                    mu.size == 100 * tokens.size && logw.size == tokens.size && cond.size == 112,
                )
                var acc = 0.0
                val ends =
                    FloatArray(tokens.size) { i ->
                        acc += (ceil(exp(logw[i])) * scale).toDouble()
                        acc.toFloat()
                    }
                require(acc.isFinite() && acc <= 2048) {
                    "Sentence exceeded supported audio length"
                }
                val n = acc.toFloat().toInt()
                if (n < 2) continue
                val padded = (n + 1) / 2 * 2
                var tok = 0
                val map =
                    IntArray(n) { frame ->
                        while (tok < ends.lastIndex && ends[tok] <= frame) tok++
                        tok
                    }
                val expanded =
                    FloatArray(100 * padded) { i ->
                        val f = i % padded
                        if (f < n) mu[i / padded * tokens.size + map[f]] else 0f
                    }
                val mask = FloatArray(padded) { if (it < n) 1f else 0f }
                val rng = java.util.Random()
                val temperature = settings.getDouble("temperature").toFloat()
                val x = FloatArray(expanded.size) { rng.nextGaussian().toFloat() * temperature }
                val steps = settings.getInt("n_timesteps")
                require(steps in 1..16)
                val width = padded.toLong()
                repeat(steps) { step ->
                    if (cancelled()) return
                    val v =
                        run(
                                1,
                                mapOf(
                                    "x" to floats(x, 1, 100, width),
                                    "mask" to floats(mask, 1, 1, width),
                                    "mu" to floats(expanded, 1, 100, width),
                                    "t" to floats(floatArrayOf(step.toFloat() / steps), 1),
                                    "cond" to floats(cond, 1, 112),
                                ),
                                "v",
                            )
                            .single()
                    require(v.size == x.size)
                    for (i in x.indices) x[i] += v[i] / steps
                }
                if (cancelled()) return
                val stats = cfg.getJSONArray("mel_stats")
                val mean = stats.getDouble(0).toFloat()
                val std = stats.getDouble(1).toFloat()
                val mel = FloatArray(100 * n) { x[it / n * padded + it % n] * std + mean }
                val (real, imag) =
                    run(2, mapOf("mel" to floats(mel, 1, 100, n.toLong())), "real", "imag")
                val wav = istft(real, imag, n, ::cancelled) ?: return
                if (
                    emitted &&
                        !sink.onAudioAvailable(
                            FloatArray(
                                (settings.optDouble("sentence_pause_s", .15) * 24000).toInt(),
                            ),
                        )
                )
                    return
                if (cancelled() || !sink.onAudioAvailable(wav)) return
                emitted = true
            }
        }
        require(emitted || cancelled()) { "No readable words in the selected model language" }
    }

    private fun istft(
        real: FloatArray,
        imag: FloatArray,
        frames: Int,
        cancelled: () -> Boolean,
    ): FloatArray? {
        require(real.size == 513 * frames && imag.size == real.size)
        val out = DoubleArray(1024 + 256 * (frames - 1))
        val norm = DoubleArray(out.size)
        val spec = DoubleArray(2048)
        for (t in 0 until frames) {
            if (cancelled()) return null
            for (k in 0..512) {
                spec[2 * k] = real[k * frames + t].toDouble()
                spec[2 * k + 1] = imag[k * frames + t].toDouble()
                if (k in 1..511) {
                    val j = (1024 - k) * 2
                    spec[j] = spec[2 * k]
                    spec[j + 1] = -spec[2 * k + 1]
                }
            }
            fft.complexInverse(spec, true)
            for (j in window.indices) {
                val offset = t * 256 + j
                out[offset] += window[j] * spec[2 * j]
                norm[offset] += window[j] * window[j]
            }
        }
        return FloatArray(out.size - 1024) { i ->
            val v = out[512 + i] / norm[512 + i]
            require(v.isFinite())
            v.coerceIn(-1.0, 1.0).toFloat()
        }
    }
}
