package com.nekospeak.tts.engine

import com.nekospeak.tts.data.engineSettings

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import java.io.File
import java.nio.LongBuffer

/**
 * Arabic diacritization (tashkeel) using the Libtashkeel ONNX model.
 *
 * Adds missing vowel/harakat marks to undiacritized Arabic text so that the
 * downstream phonemizer (eSpeak) can produce correct phonemes. Without this,
 * unvocalized Arabic TTS is essentially unusable.
 *
 * Faithful Kotlin port of mush42/libtashkeel (`crates/core/src/lib.rs` +
 * `backend/ort.rs`). The model is the char+hint encoder mirrored at
 * `TigreGotico/libtashkeel-diacritizer` (MIT), which is the same family used
 * by rhasspy/piper-phonemize.
 *
 * Model I/O contract (positional, matching the Rust `ort::inputs!` order):
 *   inputs[0] = input_ids   : int64[1, seq]   (Arabic char ids)
 *   inputs[1] = diac_ids    : int64[1, seq]   (existing-haraka hint ids)
 *   inputs[2] = input_length: int64[1]        (actual seq length)
 *   outputs[0]= target_ids  : uint8[1, seq]   (predicted diacritic class per char)
 *   outputs[1]= logits      : float32         (raw logits, unused for basic mode)
 *
 * Addresses: https://github.com/siva-sub/NekoSpeak/issues/8
 */
class ArabicDiacritizer(
    private val context: Context,
    private val threads: () -> Int = { engineSettings(context).cpuThreads },
) {
    companion object {
        private const val TAG = "ArabicDiacritizer"

        /** Libtashkeel's own hard char limit. */
        private const val CHAR_LIMIT = 12000

        /** Model + maps location relative to filesDir. Downloaded on demand. */
        const val MODEL_REL_PATH = "arabic/libtashkeel.onnx"

        // ---- Character/id maps (copied verbatim from libtashkeel.maps.json) ----

        // input vocab: Arabic letter / punctuation -> id
        private val INPUT_ID_MAP: Map<Char, Long> =
            mapOf(
                '_' to 0,
                ' ' to 1,
                '#' to 2,
                '!' to 3,
                '"' to 4,
                '(' to 5,
                ')' to 6,
                '-' to 7,
                '.' to 8,
                '/' to 9,
                ':' to 10,
                '[' to 11,
                ']' to 12,
                '«' to 13,
                '»' to 14,
                '،' to 15,
                '؛' to 16,
                '؟' to 17,
                'ء' to 18,
                'آ' to 19,
                'أ' to 20,
                'ؤ' to 21,
                'إ' to 22,
                'ئ' to 23,
                'ا' to 24,
                'ب' to 25,
                'ة' to 26,
                'ت' to 27,
                'ث' to 28,
                'ج' to 29,
                'ح' to 30,
                'خ' to 31,
                'د' to 32,
                'ذ' to 33,
                'ر' to 34,
                'ز' to 35,
                'س' to 36,
                'ش' to 37,
                'ص' to 38,
                'ض' to 39,
                'ط' to 40,
                'ظ' to 41,
                'ع' to 42,
                'غ' to 43,
                'ف' to 44,
                'ق' to 45,
                'ك' to 46,
                'ل' to 47,
                'م' to 48,
                'ن' to 49,
                'ه' to 50,
                'و' to 51,
                'ى' to 52,
                'ي' to 53,
            )

        // hint vocab: existing-haraka string -> id (key "" = no hint)
        private val HINT_ID_MAP: Map<String, Long> =
            mapOf(
                "_" to 0,
                "" to 1,
                "ً" to 2,
                "ٌ" to 3,
                "ٍ" to 4,
                "َ" to 5,
                "ُ" to 6,
                "ِ" to 7,
                "ًّ" to 8,
                "ٌّ" to 9,
                "ٍّ" to 10,
                "َّ" to 11,
                "ُّ" to 12,
                "ِّ" to 13,
                "ْ" to 14,
                "ّ" to 15,
            )

        // target vocab: id -> diacritic string (note: no id 15 here, matches upstream)
        private val TARGET_ID_MAP: Map<Int, String> =
            mapOf(
                0 to "_",
                1 to "",
                2 to "ً",
                3 to "ٌ",
                4 to "ٍ",
                5 to "َ",
                6 to "ُ",
                7 to "ِ",
                8 to "ًّ",
                9 to "ٌّ",
                10 to "ٍّ",
                11 to "َّ",
                12 to "ُّ",
                13 to "ِّ",
                14 to "ْ",
            )

        // target ids that are meta (PAD) and must be filtered out of the output
        private val TARGET_META_CHAR_IDS: Set<Int> = setOf(0) // "_" -> INPUT_ID_MAP['_'] = 0

        // Arabic diacritic codepoints (tanween + harakat + shadda + sukoon + daggers)
        // [0x064B..0x0652]: ً ٌ ٍ َ ُ ِ ّ ْ
        private val ARABIC_DIACRITICS: Set<Char> =
            setOf(
                '\u064B',
                '\u064C',
                '\u064D',
                '\u064E',
                '\u064F',
                '\u0650',
                '\u0651',
                '\u0652',
            )

        // Western + Arabic-Indic digits collapse to the '#' numeral symbol
        private val NUMERALS: Set<Char> =
            setOf(
                '0',
                '1',
                '2',
                '3',
                '4',
                '5',
                '6',
                '7',
                '8',
                '9',
                '٠',
                '١',
                '٢',
                '٣',
                '٤',
                '٥',
                '٦',
                '٧',
                '٨',
                '٩',
            )

        // Normalize multi-diacritic sequences so shadda comes first (matches upstream)
        private val NORMALIZED_DIAC_MAP: Map<String, String> =
            mapOf(
                "َّ" to "َّ",
                "ًّ" to "ًّ",
                "ُّ" to "ُّ",
                "ٌّ" to "ٌّ",
                "ِّ" to "ِّ",
                "ٍّ" to "ٍّ",
            )
    }


    @Volatile private var session: OrtSession? = null

    @Volatile private var ready = false

    // Cached tensor I/O names (positional contract → resolve once on load)
    private var inputIdsName: String = "input_ids"
    private var diacIdsName: String = "diac_ids"
    private var inputLengthName: String = "input_length"

    /**
     * Lazily load the ONNX session. Returns false (and logs) if the model is not
     * downloaded yet; callers should fall back to the original text in that case.
     */
    private fun ensureLoaded(): Boolean {
        if (ready && session != null) return true
        val modelFile = File(context.filesDir, MODEL_REL_PATH)
        if (!modelFile.exists() || modelFile.length() < 1024) {
            Log.d(TAG, "Libtashkeel model not present at ${modelFile.absolutePath}; Arabic diacritization disabled")
            return false
        }
        return try {
            val threads = threads()
            val s = OnnxRuntimeManager.getOrCreateSession("libtashkeel", modelFile, threads)
            // Resolve positional input/output names. The model has 3 inputs and 2 outputs;
            // libtashkeel feeds them positionally, so ordering is the source of truth.
            val ins = s.inputNames.toList()
            if (ins.size >= 3) {
                inputIdsName = ins[0]
                diacIdsName = ins[1]
                inputLengthName = ins[2]
            }
            session = s
            ready = true
            Log.i(TAG, "Libtashkeel loaded (inputs=$ins, threads=$threads)")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load Libtashkeel model", t)
            ready = false
            false
        }
    }

    /**
     * Add diacritics to Arabic [text]. Returns the original text unchanged if the
     * model is unavailable or on any error, so TTS still works (just without
     * vowelization) rather than failing the whole synthesis.
     */
    fun diacritize(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return text
        if (trimmed.length > CHAR_LIMIT) {
            // Process in chunks to stay under the limit (simple split on whitespace).
            return splitIntoChunks(trimmed, CHAR_LIMIT).joinToString(" ") { diacritizeChunk(it) }
        }
        return diacritizeChunk(trimmed)
    }

    private fun diacritizeChunk(text: String): String {
        val s = session
        if (!ensureLoaded() || s == null) return text
        val env: OrtEnvironment = OnnxRuntimeManager.getEnvironment()

        val (validText, removedChars) = toValidChars(text)
        val (cleanChars, diacritics) = extractCharsAndDiacritics(validText, normalize = true)

        val inputIds = cleanChars.map { INPUT_ID_MAP[it] ?: INPUT_ID_MAP['_']!! }
        val diacIds = diacritics.map { HINT_ID_MAP[it] ?: HINT_ID_MAP[""]!! }
        val seqLength = inputIds.size
        if (seqLength == 0) return text

        var inputIdsTensor: OnnxTensor? = null
        var diacIdsTensor: OnnxTensor? = null
        var inputLengthTensor: OnnxTensor? = null
        var outputs: OrtSession.Result? = null

        try {
            val shape = longArrayOf(1, seqLength.toLong())
            inputIdsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(inputIds.toLongArray()), shape)
            diacIdsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(diacIds.toLongArray()), shape)
            inputLengthTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(seqLength.toLong())), longArrayOf(1))

            val inputs =
                mapOf(
                    inputIdsName to inputIdsTensor,
                    diacIdsName to diacIdsTensor,
                    inputLengthName to inputLengthTensor,
                )
            outputs = s.run(inputs)

            // outputs[0] = target_ids uint8[1, seq] (already argmax'd upstream)
            val targetTensor = outputs[0] as OnnxTensor
            // ONNX Runtime Java exposes uint8/byte tensors via the byte buffer view.
            val targetBuf = targetTensor.byteBuffer
            val targetIds = IntArray(seqLength) { targetBuf.get(it).toInt() and 0xFF }

            val predictedDiacritics = targetToDiacritics(targetIds)
            return annotateTextWithDiacritics(text, predictedDiacritics, removedChars)
        } catch (t: Throwable) {
            Log.w(TAG, "Diacritization failed, returning original text", t)
            return text
        } finally {
            runCatching { inputIdsTensor?.close() }
            runCatching { diacIdsTensor?.close() }
            runCatching { inputLengthTensor?.close() }
            runCatching { outputs?.close() }
        }
    }

    // ---- Helpers ported from libtashkeel core (lib.rs) ----
    // Internal visibility so unit tests can verify the text->id preprocessing
    // (the most porting-error-prone part) without needing the ONNX model.

    internal fun isDiacriticChar(c: Char): Boolean = c in ARABIC_DIACRITICS

    /** Drop chars not in the vocab (keeping vocab chars + diacritics); numerals -> '#'. */
    internal fun toValidChars(input: String): Pair<String, Set<Char>> {
        val valid = StringBuilder()
        val invalid = mutableSetOf<Char>()
        for (c in input) {
            when {
                c in INPUT_ID_MAP || c in ARABIC_DIACRITICS -> valid.append(c)
                c in NUMERALS -> valid.append('#')
                else -> invalid.add(c)
            }
        }
        return valid.toString() to invalid
    }

    /**
     * Split into base chars + per-char diacritic strings. Strips leading diacritics,
     * walks the string attaching accumulated diacritics to the following base char,
     * then drops the synthetic trailing entry (mirrors the Rust chain(pop/remove) trick).
     */
    internal fun extractCharsAndDiacritics(
        input: String,
        normalize: Boolean,
    ): Pair<String, List<String>> {
        val text = input.dropWhile { isDiacriticChar(it) }
        val cleanChars = StringBuilder()
        val diacritics = mutableListOf<String>()
        var pending = StringBuilder()

        // chain(input.chars(), once(' ')) — append a trailing space to flush the last char
        for (c in (text.asSequence() + sequenceOf(' '))) {
            if (isDiacriticChar(c)) {
                pending.append(c)
            } else {
                cleanChars.append(c)
                diacritics.add(pending.toString())
                pending = StringBuilder()
            }
        }
        // Remove the synthetic trailing entries added by the sentinel space
        // (mirrors clean.pop() + diacritics.remove(0) in Rust).
        if (cleanChars.isNotEmpty()) cleanChars.deleteCharAt(cleanChars.length - 1)
        if (diacritics.isNotEmpty()) diacritics.removeAt(0)

        if (normalize) {
            for (i in diacritics.indices) {
                val d = diacritics[i]
                if (d !in HINT_ID_MAP) {
                    diacritics[i] = NORMALIZED_DIAC_MAP[d] ?: ""
                }
            }
        }
        return cleanChars.toString() to diacritics
    }

    /** Map target ids to diacritic strings, dropping meta/PAD ids. */
    internal fun targetToDiacritics(targetIds: IntArray): List<String> =
        targetIds
            .filter { it !in TARGET_META_CHAR_IDS }
            .map { TARGET_ID_MAP[it] ?: "" }

    /** Re-insert predicted diacritics into the ORIGINAL text, skipping chars that were
     *  already diacritics or were removed during validation. */
    internal fun annotateTextWithDiacritics(
        input: String,
        diacritics: List<String>,
        removedChars: Set<Char>,
    ): String {
        val out = StringBuilder()
        var idx = 0
        for (c in input) {
            when {
                // Existing diacritic: preserved verbatim (never re-annotated,
                // and it does not consume a predicted slot).
                c in ARABIC_DIACRITICS -> {
                    out.append(c)
                }

                c in removedChars -> {
                    out.append(c)
                }

                else -> {
                    out.append(c)
                    if (idx < diacritics.size) {
                        out.append(diacritics[idx])
                        idx++
                    }
                }
            }
        }
        return out.toString()
    }

    /** Greedy whitespace split that keeps every chunk under [limit] chars. */
    private fun splitIntoChunks(
        text: String,
        limit: Int,
    ): List<String> {
        val words = text.split(' ').filter { it.isNotEmpty() }
        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        for (w in words) {
            if (current.isNotEmpty() && current.length + 1 + w.length > limit) {
                chunks.add(current.toString())
                current.setLength(0)
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(w)
        }
        if (current.isNotEmpty()) chunks.add(current.toString())
        return chunks
    }
}
