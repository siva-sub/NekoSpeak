package com.nekospeak.tts.engine.supertonic

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.regex.Pattern

/**
 * Supertonic Unicode text processor + voice-style loader + sentence chunker.
 *
 * Faithful port of supertone-inc/supertonic `py/helper.py`:
 *   - UnicodeProcessor.__call__ / _preprocess_text
 *   - load_voice_style / Style
 *   - chunk_text
 *
 * Text is NFKD-normalized, emoji/symbol-cleaned, wrapped with `<lang>...</lang>`
 * tags, then each char is mapped through the unicode indexer to a token id.
 * Output: textIds[1, seq] (long) + textMask[1,1,seq] (float, flattened for ONNX).
 */
class SupertonicTextProcessor private constructor(
    /** Token id per codepoint value. Indexed by `(codepoint and 0xFFFF)`. */
    private val indexer: LongArray,
) {
    /** Construct from JSON (official HF `unicode_indexer.json` format). */
    constructor(indexerJson: String) : this(parseIndexerJson(indexerJson))

    /** Process a single (text, lang) pair into (textIds, textMask) flattened for bsz=1. */
    fun process(
        text: String,
        lang: String,
    ): Pair<LongArray, FloatArray> {
        val processed = preprocess(text, lang)
        // upstream iterates by char and indexes by ord(); supplementary chars are removed upstream.
        val unicodeVals = IntArray(processed.length) { processed[it].code and 0xFFFF }
        val seq = unicodeVals.size
        val textIds = LongArray(seq) { indexer.getOrElse(unicodeVals[it]) { 0L } }
        val textMask = FloatArray(seq) { 1.0f }
        return textIds to textMask
    }

    private fun preprocess(
        text: String,
        lang: String,
    ): String {
        var t = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKD)
        t = removeEmojis(t)
        // dash / symbol replacements (verbatim from upstream)
        val replacements =
            mapOf(
                "–" to "-",
                "‑" to "-",
                "—" to "-",
                "_" to " ",
                "\u201C" to "\"",
                "\u201D" to "\"",
                "\u2018" to "'",
                "\u2019" to "'",
                "´" to "'",
                "`" to "'",
                "[" to " ",
                "]" to " ",
                "|" to " ",
                "/" to " ",
                "#" to " ",
                "→" to " ",
                "←" to " ",
            )
        for ((k, v) in replacements) t = t.replace(k, v)
        t = t.replace(Regex("[♥☆♡©\\\\]"), "")
        for ((k, v) in mapOf("@" to " at ", "e.g.," to "for example, ", "i.e.," to "that is, ")) {
            t = t.replace(k, v)
        }
        // collapse space-before-punctuation
        t = t.replace(" ,", ",")
        t = t.replace(" .", ".")
        t = t.replace(" !", "!")
        t = t.replace(" ?", "?")
        t = t.replace(" ;", ";")
        t = t.replace(" :", ":")
        t = t.replace(" '", "'")
        while (t.contains("\"\"")) t = t.replace("\"\"", "\"")
        while (t.contains("''")) t = t.replace("''", "'")
        while (t.contains("``")) t = t.replace("``", "`")
        t = t.replace(Regex("\\s+"), " ").trim()
        // add trailing period if no terminal punctuation
        if (!t.endsWithOneOf(".!?;:,'\")]}…。」』】〉》›»", includeQuotes = true) && t.isNotEmpty()) {
            t += "."
        }
        val safeLang = if (lang in SupertonicEngine.SUPPORTED_LANGS) lang else "na"
        return "<$safeLang>$t</$safeLang>"
    }

    private fun String.endsWithOneOf(
        chars: String,
        includeQuotes: Boolean,
    ): Boolean {
        if (isEmpty()) return false
        val last = last()
        return chars.indexOf(last) >= 0
    }

    private fun removeEmojis(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val cc = Character.charCount(cp)
            if (!isEmoji(cp)) sb.appendCodePoint(cp)
            i += cc
        }
        return sb.toString()
    }

    private fun isEmoji(cp: Int): Boolean =
        cp in 0x1F600..0x1F64F || cp in 0x1F300..0x1F5FF || cp in 0x1F680..0x1F6FF ||
            cp in 0x1F700..0x1F77F || cp in 0x1F780..0x1F7FF || cp in 0x1F800..0x1F8FF ||
            cp in 0x1F900..0x1F9FF || cp in 0x1FA00..0x1FA6F || cp in 0x1FA70..0x1FAFF ||
            cp in 0x2600..0x26FF || cp in 0x2700..0x27BF || cp in 0x1F1E6..0x1F1FF

    companion object {
        /** Parse official HF `unicode_indexer.json` (flat JSON array of token ids). */
        private fun parseIndexerJson(json:String):LongArray = Gson().fromJson(json,LongArray::class.java).also { require(it.size==65536){"Invalid Supertonic 3 Unicode index"} }
        /**
         * Load indexer from raw int32 binary (sherpa-onnx `unicode_indexer.bin` format).
         * Format: raw little-endian int32_t array, indexed by codepoint value.
         */
        fun fromBinary(bytes: ByteArray): SupertonicTextProcessor {
            val count = bytes.size / 4
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val indexer = LongArray(count)
            for (i in 0 until count) {
                indexer[i] = buffer.getInt(i * 4).toLong()
            }
            return SupertonicTextProcessor(indexer)
        }
    }
}

/**
 * Holds the ttl + dp style tensors for one voice (bsz=1).
 * Created from a Voice Builder / built-in JSON: {style_ttl:{data,dims,type}, style_dp:{...}}.
 */
class SupertonicStyle private constructor(
    val ttlTensor: OnnxTensor,
    val dpTensor: OnnxTensor,
) {
    companion object {
        fun load(
            json: String,
            env: OrtEnvironment,
        ): SupertonicStyle {
            val gson = Gson()
            val root =
                gson.fromJson(json, JsonObject::class.java)
            val ttl = buildStyleTensor(root.getAsJsonObject("style_ttl"), env, longArrayOf(1,50,256))
            try {
                return SupertonicStyle(ttl, buildStyleTensor(root.getAsJsonObject("style_dp"), env, longArrayOf(1,8,16)))
            } catch (failure: Throwable) { ttl.close(); throw failure }
        }

        /** Reconstruct a float tensor from the JSON {data:[...], dims:[1,d1,d2]} triplet. */
        private fun buildStyleTensor(
            obj: JsonObject,
            env: OrtEnvironment,
            expectedShape:LongArray,
        ): OnnxTensor {
            val dims = obj.getAsJsonArray("dims").map { it.asLong }.toLongArray()
            require(dims.contentEquals(expectedShape) && obj.get("type")?.asString=="float32") { "Invalid style shape" }
            val values = obj.getAsJsonArray("data")
            val data = FloatArray((dims[1] * dims[2]).toInt())
            var i = 0
            fun append(value: com.google.gson.JsonElement, axis: Int) {
                if (axis == dims.size) { data[i++] = value.asFloat; return }
                val row = value.asJsonArray
                require(row.size().toLong() == dims[axis]) { "Style data disagrees with dimension $axis" }
                row.forEach { append(it, axis + 1) }
            }
            if (values.firstOrNull()?.isJsonArray == true) append(values, 0)
            else {
                require(values.size() == data.size) { "Invalid flat style length" }
                values.forEach { data[i++] = it.asFloat }
            }
            return OnnxTensor.createTensor(env, FloatBuffer.wrap(data), dims)
        }

        /**
         * Load a single voice from the sherpa-onnx `voice.bin` binary format.
         *
         * Format (matching sherpa-onnx ParseVoiceStyleFromBinary):
         *   - 6 × int64 header: [num_speakers, ttl_dim1, ttl_dim2, num_speakers, dp_dim1, dp_dim2]
         *   - ttl_data: num_speakers × ttl_dim1 × ttl_dim2 floats (all voices concatenated)
         *   - dp_data: num_speakers × dp_dim1 × dp_dim2 floats
         *
         * This method extracts ONE voice by [sid] (0-9) and creates [1, dim1, dim2] tensors.
         */
        fun fromVoiceBin(
            bytes: ByteArray,
            sid: Int,
            env: OrtEnvironment,
        ): SupertonicStyle {
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            // Read 6×int64 dims header
            val ttlSpeakers = buffer.getLong(0)
            val ttlDim1 = buffer.getLong(8)
            val ttlDim2 = buffer.getLong(16)
            val dpSpeakers = buffer.getLong(24)
            val dpDim1 = buffer.getLong(32)
            val dpDim2 = buffer.getLong(40)
            val headerBytes = 48 // 6 × 8

            // Slice ttl data for this sid: [sid, ttlDim1, ttlDim2] from [num_speakers, ttlDim1, ttlDim2]
            val ttlPerVoice = (ttlDim1 * ttlDim2).toInt()
            val ttlTotalFloats = (ttlSpeakers * ttlDim1 * ttlDim2).toInt()
            val ttlFloatStart = (headerBytes / 4) + sid * ttlPerVoice
            val ttlData = FloatArray(ttlPerVoice)
            val ttlFloatBuf = buffer.asFloatBuffer()
            ttlFloatBuf.position(ttlFloatStart)
            ttlFloatBuf.get(ttlData)

            // Slice dp data for this sid: [sid, dpDim1, dpDim2] from [num_speakers, dpDim1, dpDim2]
            val dpPerVoice = (dpDim1 * dpDim2).toInt()
            val dpFloatStart = (headerBytes / 4) + ttlTotalFloats + sid * dpPerVoice
            val dpData = FloatArray(dpPerVoice)
            ttlFloatBuf.position(dpFloatStart) // reuse same float buffer view
            ttlFloatBuf.get(dpData)

            val ttlTensor =
                OnnxTensor.createTensor(env, FloatBuffer.wrap(ttlData), longArrayOf(1, ttlDim1, ttlDim2))
            val dpTensor =
                OnnxTensor.createTensor(env, FloatBuffer.wrap(dpData), longArrayOf(1, dpDim1, dpDim2))
            return SupertonicStyle(ttlTensor, dpTensor)
        }
    }

    fun close() {
        runCatching { ttlTensor.close() }
        runCatching { dpTensor.close() }
    }
}

/** Sentence/paragraph chunker matching upstream chunk_text (max_len default 300, 120 for ko/ja). */
object SupertonicChunker {
    private val ABBREVS =
        listOf(
            "Dr.",
            "Mr.",
            "Mrs.",
            "Ms.",
            "Prof.",
            "Sr.",
            "Jr.",
            "St.",
            "Ave.",
            "Rd.",
            "Blvd.",
            "Dept.",
            "Inc.",
            "Ltd.",
            "Co.",
            "Corp.",
            "etc.",
            "vs.",
            "i.e.",
            "e.g.",
            "Ph.D.",
        )

    fun chunk(
        text: String,
        maxLen: Int = 300,
    ): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return listOf("")
        val paragraphs = trimmed.split(Regex("\\n\\s*\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
        val chunks = mutableListOf<String>()
        for (para in paragraphs) {
            if (para.length <= maxLen) {
                chunks.add(para)
                continue
            }
            val sentences = splitSentences(para)
            val current = StringBuilder()
            for (sentence in sentences) {
                val s = sentence.trim()
                if (s.isEmpty()) continue
                if (current.isNotEmpty() && current.length + 1 + s.length > maxLen) {
                    chunks.add(current.toString().trim())
                    current.setLength(0)
                }
                if (current.isNotEmpty()) current.append(' ')
                current.append(s)
            }
            if (current.isNotEmpty()) chunks.add(current.toString().trim())
        }
        if (chunks.isEmpty()) listOf("")
        return if (chunks.isEmpty()) listOf("") else chunks
    }

    private fun splitSentences(text: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            sb.append(c)
            if ((c == '.' || c == '!' || c == '?') && i + 1 < text.length && text[i + 1].isWhitespace()) {
                // Avoid splitting on abbreviations ending just before this position.
                val prefix = sb.toString().trimEnd()
                val isAbbrev = ABBREVS.any { prefix.endsWith(it) }
                if (!isAbbrev) {
                    out.add(sb.toString())
                    sb.setLength(0)
                }
            }
            i++
        }
        if (sb.isNotEmpty()) out.add(sb.toString())
        return out
    }
}
