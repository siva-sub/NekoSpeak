package com.nekospeak.tts.engine.paradee

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.nekospeak.tts.engine.EspeakWrapper
import com.nekospeak.tts.engine.SynthesisRequest
import com.nekospeak.tts.engine.TtsAudioSink
import com.nekospeak.tts.engine.TtsEngine
import com.nekospeak.tts.engine.misaki.EspeakG2pMapping
import org.json.JSONObject
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.security.MessageDigest

/** Pinned Paradee graph; the index into config.voices selects both speaker and language. */
class ParadeeEngine(private val context: Context, private val directory: File,
    private val bundled: Boolean = false,
    private val sessions: com.nekospeak.tts.engine.OnnxSessions = com.nekospeak.tts.engine.OnnxRuntimeManager,
) : TtsEngine {
    private val frontend = com.nekospeak.tts.engine.Phonemizer(context)
    private var lease: com.nekospeak.tts.engine.SessionLease? = null
    private val session get() = lease?.session
    private lateinit var config: JSONObject
    private val env get() = sessions.getEnvironment()

    private fun verified(path: String, digest: String): File {
        val file = File(directory, path)
        fun matches(candidate: File): Boolean {
            if (!candidate.isFile) return false
            val hash = MessageDigest.getInstance("SHA-256")
            candidate.inputStream().use { input ->
                val buf = ByteArray(65536); while (true) { val n = input.read(buf); if (n < 0) break; hash.update(buf,0,n) }
            }
            return hash.digest().joinToString("") { "%02x".format(it) } == digest
        }
        if (bundled && !matches(file)) {
            val parent = requireNotNull(file.parentFile); parent.mkdirs()
            val tmp = File.createTempFile("paradee-", ".tmp", parent)
            try {
                context.assets.open("paradee/$path").use { src -> tmp.outputStream().use { dst -> src.copyTo(dst) } }
                check(matches(tmp)) { "Invalid packaged Paradee file: $path" }
                java.nio.file.Files.move(tmp.toPath(),file.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            } finally { tmp.delete() }
        } else if (!bundled) {
            if (!file.isFile) throw java.io.FileNotFoundException(path)
            check(matches(file)) { "Invalid Paradee file: $path" }
        }
        return file
    }

    override suspend fun initialize(): Boolean {
        if (session != null) return true
        config = JSONObject(verified("config.json", "021428dbdf35d2cc1d25f66e012ca2fef0439326eb3d60bea79955e223fdd713").readText())
        check(config.getInt("sample_rate") == 24000)
        val graph = verified("onnx/paradee_int8.onnx", "f68ed87562d040693dd0dd34e99c11b35ca24294e2149b840503bd1f25a2199f")
        frontend.load()
        lease = sessions.acquire(graph, 1)
        return true
    }

    internal data class Input(val phones: String, val ids: LongArray, val voice: Int)

    internal fun encode(request: SynthesisRequest): Input {
        check(isInitialized())
        val (voice, phones) = prepare(request)
        return tokens(voice, phones)
    }

    private fun prepare(request: SynthesisRequest): Pair<String, String> {
        val voice = request.voice ?: "af_heart"
        require(voice in getVoices() && request.speed.isFinite() && request.speed > 0f)
        val lang = config.getJSONObject("languages").getString(voice)
        val vocab = config.getJSONObject("vocab")
        val phones = frontend.phonemize(request.text, lang).filter { vocab.has(it.toString()) }
        require(phones.isNotBlank()) { "No pronounceable input for $lang" }
        return voice to phones
    }

    private fun tokens(voice: String, phones: String): Input {
        val vocab = config.getJSONObject("vocab")
        require(phones.length + 2 in 3..512)
        val ids = LongArray(phones.length + 2)
        phones.forEachIndexed { i, phone -> ids[i + 1] = vocab.getLong(phone.toString()).also { require(it > 0) } }
        return Input(phones, ids, config.getJSONArray("voices").let { a -> (0 until a.length()).first { a.getString(it) == voice } })
    }

    override suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink) {
        if (request.isCancelled() || sink.isCancelled()) return
        val model = checkNotNull(session) { "Paradee is not initialized" }
        val (speaker, phones) = prepare(request)
        for (part in com.nekospeak.tts.engine.kokoro.KokoroPipeline.chunk(phones, 510)) {
            if (request.isCancelled() || sink.isCancelled()) return
            val input = tokens(speaker, part)
            OnnxTensor.createTensor(env, LongBuffer.wrap(input.ids), longArrayOf(1, input.ids.size.toLong())).use { ids ->
                OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(input.voice.toLong())), longArrayOf(1)).use { voice ->
                    OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(request.speed)), longArrayOf(1)).use { speed ->
                        model.run(mapOf("input_ids" to ids, "voice" to voice, "speed" to speed), setOf("waveform")).use { result ->
                            val audio = ((result[0].value as Array<*>).single() as FloatArray)
                            check(audio.isNotEmpty() && audio.all { it.isFinite() }) { "Invalid Paradee waveform" }
                            if (request.isCancelled() || sink.isCancelled() || !sink.onAudioAvailable(audio)) return
                        }
                    }
                }
            }
        }
    }

    override fun getSampleRate() = 24000
    override fun getVoices() = if (isInitialized()) config.getJSONArray("voices").let { a -> List(a.length(), a::getString) } else emptyList()
    override fun isInitialized() = session != null
    override fun release() { lease?.close(); lease = null }
}
