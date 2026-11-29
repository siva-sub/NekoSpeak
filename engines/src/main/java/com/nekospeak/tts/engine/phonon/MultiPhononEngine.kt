package com.nekospeak.tts.engine.phonon

import ai.onnxruntime.*
import android.content.Context
import com.nekospeak.tts.data.PhononLibrary
import com.nekospeak.tts.engine.*
import java.io.File
import java.nio.*
import org.json.JSONObject

/**
 * Greedy CPU rollout of the revision-pinned melser ONNX export. One result owns its native KV cache
 * until the next step.
 */
class MultiPhononEngine(private val context: Context) : TtsEngine {
    private val env
        get() = OnnxRuntimeManager.getEnvironment()

    private val lock = Any()
    private val sessions = mutableListOf<OrtSession>()
    private lateinit var tok: PhononTokenizer
    @Volatile private var ready = false
    @Volatile private var stopped = false

    override suspend fun initialize(): Boolean =
        synchronized(lock) {
            if(!com.nekospeak.tts.data.PhononTerms.allowed(context,PhononLibrary.MULTI))return@synchronized false
            if (ready) return@synchronized true
            val dir = File(context.filesDir, "phonon_multi")
            tok = PhononTokenizer(File(dir, "assets/tokenizer.json"))
            try {
                OrtModelLoader.createSessionOptions(4).use { o ->
                    for (name in listOf("core", "flow", "codec_decoder")) sessions +=
                        OrtModelLoader.loadModel(env, File(dir, "models/fp32/$name.onnx"), o)
                }
                ready = true
                true
            } catch (t: Throwable) {
                release()
                throw t
            }
        }

    private fun f(a: FloatArray, vararg shape: Long) =
        OnnxTensor.createTensor(env, FloatBuffer.wrap(a), shape)

    private fun l(a: LongArray, vararg shape: Long) =
        OnnxTensor.createTensor(env, LongBuffer.wrap(a), shape)

    private fun out(r: OrtSession.Result, name: String) = r.get(name).get() as OnnxTensor

    private fun run(
        i: Int,
        owned: Map<String, OnnxTensor>,
        borrowed: Map<String, OnnxTensor> = emptyMap(),
    ): OrtSession.Result =
        try {
            sessions[i].run(owned + borrowed)
        } finally {
            owned.values.forEach { it.close() }
        }

    private fun voice(id: String): FloatArray {
        val f = PhononLibrary.voiceFile(context, id)
        require(f.length() in (4L * 512 * 125 + 10)..(4L * 512 * 125 + 65544))
        val buf = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val n = buf.long.toInt()
        require(n in 2..65536)
        val h = ByteArray(n)
        buf.get(h)
        val spec = JSONObject(h.toString(Charsets.UTF_8)).getJSONObject("speaker_wavs")
        val shape = spec.getJSONArray("shape")
        require(
            spec.getString("dtype") == "F32" &&
                shape.length() == 3 &&
                shape.getInt(0) == 1 &&
                shape.getInt(1) == 512 &&
                shape.getInt(2) == 125 &&
                buf.remaining() == 512 * 125 * 4,
        )
        val offsets=spec.getJSONArray("data_offsets"); require(offsets.length()==2 && offsets.getLong(0)==0L && offsets.getLong(1)==512L*125*4)
        val src = buf.asFloatBuffer()
        return FloatArray(512 * 125) { src.get((it % 512) * 125 + it / 512) }
    }

    override suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink) {
        synchronized(lock) {
            check(ready)
            stopped = false
            val v =
                voice(request.voice ?: PhononLibrary.starters.first { it.language == "en" }.multiId)
            fun cancel() = stopped || request.isCancelled() || sink.isCancelled()
            val words = request.text.trim().split(Regex("\\s+"))
            var phrase = StringBuilder()
            fun flush(): Boolean {
                if (phrase.isEmpty()) return true
                val ids = tok.encode(phrase.toString())
                phrase = StringBuilder()
                for (group in ids.asList().chunked(64)) {
                    if (cancel()) return false
                    val audio = render(group.toLongArray(), v, ::cancel) ?: return false
                    if (!sink.onAudioAvailable(audio)) return false
                }
                return true
            }
            for (w in words) {
                if (w.isEmpty()) continue
                if (phrase.isNotEmpty() && tok.encode("$phrase $w").size > 64 && !flush()) return
                if (phrase.isNotEmpty()) phrase.append(' ')
                phrase.append(w)
            }
            flush()
        }
    }

    private fun render(tokens: LongArray, v: FloatArray, cancel: () -> Boolean): FloatArray? {
        val s = 125 + tokens.size + 1
        val ids = LongArray(s) { 5 }
        tokens.copyInto(ids, 125)
        ids[s - 1] = 4
        val seq = s.toLong()
        val prompt = FloatArray(s * 512)
        v.copyInto(prompt)
        var state =
            run(
                0,
                mapOf(
                    "input_ids" to l(ids, 1, seq),
                    "prompt_latents" to f(prompt, 1, seq, 512),
                    "audio_latents" to f(FloatArray(s * 32), 1, seq, 32),
                    "attention_mask" to l(LongArray(s) { 1 }, 1, seq),
                    "position_ids" to l(LongArray(s) { it.toLong() }, 1, seq),
                    "past_keys" to f(floatArrayOf(), 9, 1, 8, 0, 64),
                    "past_values" to f(floatArrayOf(), 9, 1, 8, 0, 64),
                ),
            )
        val frames = ArrayList<FloatArray>()
        var tail = -1
        try {
            for (step in 0 until 320) {
                if (cancel()) return null
                val h = out(state, "hidden").floatBuffer
                h.position(h.limit() - 512)
                val cond = FloatArray(512)
                h.get(cond)
                val e = out(state, "eos").floatBuffer
                val eos = e.get(e.limit() - 1)
                val velocity = FloatArray(32)
                run(
                        1,
                        mapOf(
                            "condition" to f(cond, 1, 512),
                            "latents" to f(FloatArray(32), 1, 32),
                            "start_time" to f(floatArrayOf(0f), 1, 1),
                            "end_time" to f(floatArrayOf(1f), 1, 1),
                        ),
                    )
                    .use { res ->
                        out(res, "velocity").floatBuffer.get(velocity)
                        frames +=
                            FloatArray(32).also { out(res, "audio_latent").floatBuffer.get(it) }
                    }
                if (eos > 4 && tail < 0) tail = 1
                if (tail == 0) break
                if (tail > 0) tail--
                val p = seq + step
                val next =
                    run(
                        0,
                        mapOf(
                            "input_ids" to l(longArrayOf(6), 1, 1),
                            "prompt_latents" to f(FloatArray(512), 1, 1, 512),
                            "audio_latents" to f(velocity, 1, 1, 32),
                            "attention_mask" to l(LongArray(p.toInt() + 1) { 1 }, 1, p + 1),
                            "position_ids" to l(longArrayOf(p), 1, 1),
                        ),
                        mapOf(
                            "past_keys" to out(state, "present_keys"),
                            "past_values" to out(state, "present_values"),
                        ),
                    )
                state.close()
                state = next
            }
        } finally {
            state.close()
        }
        if (cancel()) return null
        val lat = FloatArray(frames.size * 32)
        frames.forEachIndexed { i, frame -> frame.copyInto(lat, i * 32) }
        return run(2, mapOf("latents" to f(lat, 1, frames.size.toLong(), 32))).use {
            val b = out(it, "audio").floatBuffer
            FloatArray(b.remaining()).also { a ->
                b.get(a)
                check(a.size == frames.size * 1920 && a.all { it.isFinite() })
            }
        }
    }

    override fun getSampleRate() = 24000

    override fun getVoices() = PhononLibrary.available(context).map { it.multiId }

    override fun isInitialized() = ready

    override fun stop() {
        stopped = true
    }

    override fun release() {
        stopped = true
        synchronized(lock) {
            ready = false
            sessions.asReversed().forEach { it.close() }
            sessions.clear()
        }
    }
}
