package com.nekospeak.tts.engine.mithi

import ai.onnxruntime.*
import android.content.Context
import com.nekospeak.tts.data.MithiCatalog
import com.nekospeak.tts.data.VoiceDefinitions
import com.nekospeak.tts.engine.*
import java.io.File
import java.nio.*
import java.text.Normalizer
import java.util.zip.GZIPInputStream
import kotlin.math.*
import org.json.JSONArray
import org.json.JSONObject

/**
 * Oomni native mobile graph pipeline. Graphs and speaker data are downloaded, never executable
 * scripts.
 */
class MithiEngine(
    private val context: Context,
    private val sessions: OnnxSessions,
    private val id: String,
) : TtsEngine {
    private val tiny = id == "mithi_tiny"
    private val flash = id == "mithi_flash"
    private var conditioning: FlashConditioning? = null
    private val phon = Phonemizer(context)
    private val graphs = mutableMapOf<String, OrtSession>()
    private lateinit var meta: JSONObject
    private lateinit var voices: JSONObject
    private lateinit var vocab: JSONObject
    private lateinit var depth: MithiDepth
    private var pieces: MithiEdgePieces? = null
    private var scratch: File? = null
    @Volatile private var stopped = false

    override suspend fun initialize(): Boolean {
        if (isInitialized()) return true
        val source = File(context.filesDir, id)
        val dir =
            java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "mithi-").toFile()
        scratch = dir
        try {
            for (part in if (flash) emptyList() else MithiCatalog.files(id)) {
                val dest = File(dir, part.name.removeSuffix(".gz"))
                val src = File(source, part.name)
                val stream = if (tiny) context.assets.open("mithi_tiny/${part.name.removeSuffix(".gz")}") else {
                    require(src.length() == part.size.toLong()); src.inputStream()
                }
                stream.use { raw ->
                    (if (!tiny && part.name.endsWith(".gz")) GZIPInputStream(raw) else raw).use { input ->
                        dest.outputStream().use { out ->
                            val buf = ByteArray(65536)
                            var total = 0
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                total += n
                                require(total <= part.expanded)
                                out.write(buf, 0, n)
                            }
                            require(total == part.expanded)
                        }
                    }
                }
            }
            val bankDir = if (flash) source else dir
            fun json(n: String) = JSONObject(File(bankDir, n).readText())
            val cfg = json("config.json")
            vocab = cfg.getJSONObject("kokoro").getJSONObject("vocab")
            if (flash) {
                val fc = FlashConditioning(source)
                conditioning = fc
                val pair = fc.depth(dir, cfg)
                meta = pair.first
                depth = pair.second
            } else {
                meta = json("mithi.json")
                voices = json("voices.json")
                depth = MithiDepth(dir, meta)
            }
            if (!tiny) pieces = MithiEdgePieces(bankDir)
            phon.load()
            OrtModelLoader.createSessionOptions(
                    minOf(4, Runtime.getRuntime().availableProcessors()),
                )
                .use { options ->
                    // Follow Oomni: graph fusion on ARM can mix signed/unsigned QLinear weights.
                    options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT)
                    for (n in
                        if (flash)
                            listOf(
                                "indic_encoder",
                                "writer_read",
                                "writer_step",
                                "kokoro_text",
                                "kokoro_decode",
                            )
                        else
                            listOf(
                                if (tiny) "word_encoder" else "bert",
                                "reader",
                                "writer_mem",
                                "writer_kv",
                                "decoder",
                            )) graphs[n] =
                        OrtModelLoader.loadModel(
                            sessions.getEnvironment(),
                            File(bankDir, "$n.onnx"),
                            options,
                        )
                }
            // ORT has opened the self-contained graphs; no expanded cache survives normal loading.
            // External-data Flash graphs stay in the installed bank, not this temporary directory.
            if (dir.deleteRecursively()) scratch = null
            return true
        } catch (t: Throwable) {
            release()
            throw t
        }
    }

    override fun isInitialized() = graphs.size == 5

    override fun getSampleRate() = 24000

    override fun getVoices() = VoiceDefinitions.getVoicesForModel(id).map { it.id }

    override fun stop() {
        stopped = true
    }

    override fun release() {
        stopped = true
        graphs.values.forEach { it.close() }
        graphs.clear()
        scratch?.deleteRecursively()
        scratch = null
    }

    private fun l(a: LongArray, vararg s: Int) =
        OnnxTensor.createTensor(
            sessions.getEnvironment(),
            LongBuffer.wrap(a),
            s.map(Int::toLong).toLongArray(),
        )

    private fun f(a: FloatArray, vararg s: Int) =
        OnnxTensor.createTensor(
            sessions.getEnvironment(),
            FloatBuffer.wrap(a),
            s.map(Int::toLong).toLongArray(),
        )

    private fun b(a: ByteArray, vararg s: Int) =
        OnnxTensor.createTensor(
            sessions.getEnvironment(),
            ByteBuffer.wrap(a),
            s.map(Int::toLong).toLongArray(),
            OnnxJavaType.BOOL,
        )

    private fun run(
        n: String,
        input: Map<String, OnnxTensor>,
        vararg names: String,
    ): List<FloatArray> {
        try {
            return graphs.getValue(n).run(input).use { r ->
                names.map {
                    val v = (r.get(it).get() as OnnxTensor).floatBuffer
                    FloatArray(v.remaining()).also(v::get)
                }
            }
        } finally {
            input.values.forEach { it.close() }
        }
    }

    private fun JSONArray.strings() = List(length(), ::getString)

    private fun scalar(v: Int) = l(longArrayOf(v.toLong()), 1)

    private fun words(text: String) = text.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }

    private fun vectors(
        ws: List<String>,
        owners: IntArray,
        groups: Int,
        lang: Int,
    ): Pair<FloatArray, ByteArray> {
        val d = meta.optInt("word_dim", 768)
        val aligned = FloatArray(owners.size * d)
        val has = ByteArray(owners.size)
        if (groups != ws.size || ws.isEmpty()) return aligned to has
        val vec =
            if (tiny) {
                val cfg = meta.getJSONObject("word_encoder")
                val charMap =
                    cfg.getJSONArray("chars").strings().withIndex().associate {
                        it.value to (it.index + 2).toLong()
                    }
                val max = cfg.getInt("max_chars")
                val cps = ws.map { it.codePoints().limit(max.toLong()).toArray() }
                val n = cps.maxOf { it.size }.coerceAtLeast(1)
                val chars = LongArray(ws.size * n) { cfg.getLong("pad") }
                for ((i, w) in cps.withIndex()) w.forEachIndexed { j, c ->
                    chars[i * n + j] = charMap[String(Character.toChars(c))] ?: cfg.getLong("unk")
                }
                run(
                        "word_encoder",
                        mapOf(
                            "chars" to l(chars, 1, ws.size, n),
                            "word_mask" to b(ByteArray(ws.size) { 1 }, 1, ws.size),
                            "lang" to scalar(lang),
                        ),
                        "vec",
                    )
                    .single()
            } else {
                val (tokens, who) = pieces!!.encode(ws)
                val hidden =
                    run(
                            if (flash) "indic_encoder" else "bert",
                            mapOf(
                                (if (flash) "input_ids" else "pieces") to l(tokens, 1, tokens.size),
                            ),
                            "hidden",
                        )
                        .single()
                val out = FloatArray(ws.size * d)
                val count = IntArray(ws.size)
                for ((i, w) in who.withIndex()) if (w >= 0) {
                    count[w]++
                    for (j in 0 until d) out[w * d + j] += hidden[i * d + j]
                }
                for (i in ws.indices) for (j in 0 until d) out[i * d + j] /= maxOf(1, count[i])
                out
            }
        owners.forEachIndexed { i, w ->
            if (w >= 0) has[i] = 1
            val offset = maxOf(w, 0) * d
            vec.copyInto(aligned, i * d, offset, offset + d)
        }
        return aligned to has
    }

    override suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink) {
        stopped = false
        check(isInitialized())
        val voice = request.voice ?: "mithi:en:charvi"
        require(voice in getVoices())
        val lang = voice.split(':')[1]
        val spk = voice.substringAfterLast(':')
        fun cancelled() = stopped || sink.isCancelled() || request.isCancelled()
        val normalized =
            Normalizer.normalize(request.text, Normalizer.Form.NFC)
                .replace('।', '.')
                .replace('॥', '.')
        val langs = meta.getJSONArray("writer_langs").strings()
        val langIdx = langs.indexOf(lang)
        val pauses =
            meta.getJSONArray("pause_ids").let { a -> (0 until a.length()).map(a::getInt).toSet() }
        val breath = meta.getInt("breath_id")
        val speakers = meta.getJSONArray("voices").strings()
        val config = meta.getJSONObject("inference")
        val d = if (tiny) 192 else if (flash) 384 else 256
        val layers = if (tiny) 2 else 3
        val heads = 4
        val headDim = d / heads
        for (sentence in normalized.split(Regex("""(?<=[.!?])\s+"""))) {
            var rest = sentence.trim()
            while (rest.isNotEmpty()) {
                if (cancelled()) return
                val cut =
                    if (rest.length <= 120) rest.length
                    else rest.lastIndexOf(' ', 120).takeIf { it > 0 } ?: 120
                val text = rest.take(cut)
                rest = rest.drop(cut).trimStart()
                val ws = words(text)
                val phones = phon.mithiPhones(text, lang)
                val ids =
                    (listOf(0) +
                        phones.mapNotNull { c ->
                            vocab.optInt(c.toString(), -1).takeIf { it >= 0 }
                        } +
                        listOf(0))
                require(ids.size in 3..404) { "No readable phonemes or sentence too long" }
                val n = ids.size
                var last = -1
                var inside = false
                val owners =
                    IntArray(n) { i ->
                        val token = ids[i]
                        when {
                            i == 0 || i == n - 1 || token == 16 -> {
                                inside = false
                                -1
                            }
                            token in 1..15 -> last
                            else -> {
                                if (!inside) last++
                                inside = true
                                last
                            }
                        }
                    }
                val (wv, has) = vectors(ws, owners, last + 1, langIdx)
                val ri =
                    mutableMapOf(
                        "enc_ids" to l(ids.map(Int::toLong).toLongArray(), 1, n),
                        "word_vec" to f(wv, 1, n, wv.size / n),
                        "has_word" to b(has, 1, n),
                        "spk" to scalar(speakers.indexOf(spk)),
                        "lang" to scalar(langIdx),
                    )
                if (flash) ri["enc_pad"] = b(ByteArray(n), 1, n)
                val h = run(if (flash) "writer_read" else "reader", ri, "H").single()
                val (mk, mv) =
                    if (flash) listOf(FloatArray(0), FloatArray(0))
                    else run("writer_mem", mapOf("H" to f(h, 1, n, d)), "mem_k", "mem_v")
                var pk = FloatArray(0)
                var pv = FloatArray(0)
                val rows = mutableListOf<LongArray>()
                val dec = mutableListOf<Long>()
                val indices = mutableListOf<Long>()
                var pitch = meta.getInt("REF_P")
                var energy = meta.getInt("REF_E")
                val random = java.util.Random(config.optLong("seed", 0))
                val queue = java.util.ArrayDeque<Pair<Int, Int>>()
                ids.forEachIndexed { i, t -> queue.add(t to i) }
                while (queue.isNotEmpty()) {
                    if (cancelled()) return
                    val (t, i) = queue.removeFirst()
                    val p = rows.size
                    require(p < 820)
                    indices += i.toLong()
                    val (acc, k, v) =
                        if (flash) {
                            val nd = p + 1
                            val codes = LongArray(nd * 13)
                            rows.forEachIndexed { idx, values -> values.copyInto(codes, idx * 13) }
                            val hidden =
                                run(
                                        "writer_step",
                                        mapOf(
                                            "H" to f(h, 1, n, d),
                                            "enc_pad" to b(ByteArray(n), 1, n),
                                            "dec_ids" to l((dec + t.toLong()).toLongArray(), 1, nd),
                                            "dec_map" to l(indices.toLongArray(), 1, nd),
                                            "ctx" to l(codes, 1, nd, 13),
                                            "dec_pad" to b(ByteArray(nd), 1, nd),
                                        ),
                                        "h",
                                    )
                                    .single()
                            listOf(hidden.copyOfRange(p * d, nd * d), pk, pv)
                        } else
                            run(
                                "writer_kv",
                                mapOf(
                                    "hrow" to f(h.copyOfRange(i * d, (i + 1) * d), 1, 1, d),
                                    "dec_id" to l(longArrayOf(t.toLong()), 1, 1),
                                    "prev" to l(rows.lastOrNull() ?: LongArray(13), 1, 13),
                                    "first" to f(floatArrayOf(if (p == 0) 1f else 0f), 1),
                                    "past_k" to f(pk, layers, 1, heads, p, headDim),
                                    "past_v" to f(pv, layers, 1, heads, p, headDim),
                                    "mem_k" to f(mk, layers, 1, heads, n, headDim),
                                    "mem_v" to f(mv, layers, 1, heads, n, headDim),
                                ),
                                "h",
                                "present_k",
                                "present_v",
                            )
                    pk = k
                    pv = v
                    val row =
                        depth.sampleCodes(
                            acc,
                            t in pauses && t != breath && queue.isNotEmpty(),
                            pitch,
                            energy,
                            random,
                        )
                    rows += row
                    dec += t.toLong()
                    if (row[1] == 1L) pitch = row[8].toInt()
                    energy = row[11].toInt()
                    if (row[12] == 1L) queue.addFirst(breath to i)
                }
                val speed = request.speed.coerceIn(.25f, 4f)
                var carry = 0f
                val dur =
                    IntArray(rows.size) { i ->
                        val raw = rows[i][0].toInt()
                        val x =
                            (if (i == 0 || i == rows.lastIndex) min(raw, config.getInt("edge_max"))
                            else raw) / speed + carry
                        val y = x.roundToInt().coerceAtLeast(0)
                        carry = x - y
                        y
                    }
                val frames = dur.sum()
                require(frames in 1..1200)
                val (f0, en) = depth.prosody(rows, dur)
                val aln = FloatArray(rows.size * frames)
                var pos = 0
                for (i in dur.indices) repeat(dur[i]) { aln[i * frames + pos++] = 1f }
                if (cancelled()) return
                val style =
                    if (flash) conditioning!!.style(spk, phones.length)
                    else
                        voices.getJSONArray(spk).let { bank ->
                            FloatArray(128) { bank.getDouble(it).toFloat() }
                        }
                val audio =
                    if (flash) {
                        val nt = dec.size
                        val enc =
                            run(
                                    "kokoro_text",
                                    mapOf(
                                        "ids" to l(dec.toLongArray(), 1, nt),
                                        "lengths" to scalar(nt),
                                        "mask" to b(ByteArray(nt), 1, nt),
                                    ),
                                    "asr",
                                )
                                .single()
                        val asr = FloatArray(512 * frames)
                        for (c in 0 until 512) {
                            var t = 0
                            for (i in dur.indices) repeat(dur[i]) {
                                asr[c * frames + t++] = enc[c * nt + i]
                            }
                        }
                        run(
                                "kokoro_decode",
                                mapOf(
                                    "asr" to f(asr, 1, 512, frames),
                                    "f0" to f(f0, 1, f0.size),
                                    "en" to f(en, 1, en.size),
                                    "style" to f(style, 1, 128),
                                ),
                                "audio",
                            )
                            .single()
                    } else
                        run(
                                "decoder",
                                mapOf(
                                    "ids" to l(dec.toLongArray(), 1, dec.size),
                                    "aln" to f(aln, 1, dec.size, frames),
                                    "f0" to f(f0, 1, f0.size),
                                    "en" to f(en, 1, en.size),
                                    "style" to f(style, 1, 128),
                                ),
                                "audio",
                            )
                            .single()
                require(audio.isNotEmpty() && audio.all(Float::isFinite))
                if (cancelled() || !sink.onAudioAvailable(audio)) return
            }
        }
    }
}
