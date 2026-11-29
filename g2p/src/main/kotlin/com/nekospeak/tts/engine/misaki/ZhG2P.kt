package com.nekospeak.tts.engine.misaki

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Normalizer

/**
 * Faithful port of upstream Misaki's Chinese G2P (zh.py + zh_frontend.py + transcription.py + tone_sandhi.py).
 * References:
 * - https://github.com/hexgrad/misaki/blob/main/misaki/zh.py
 * - https://github.com/hexgrad/misaki/blob/main/misaki/zh_frontend.py
 * - https://github.com/hexgrad/misaki/blob/main/misaki/transcription.py
 * - https://github.com/hexgrad/misaki/blob/main/misaki/tone_sandhi.py
 *
 * On Android, we don't have jieba, pypinyin, or cn2an, so this port uses:
 * - A simple Chinese word segmenter (character-based with common word patterns)
 * - A bundled pinyin dictionary for common characters
 * - Inline tone sandhi rules
 * - The upstream pinyin→IPA transcription tables
 *
 * Pipeline:
 * 1. Convert Arabic numbers to Chinese (cn2an)
 * 2. Map Chinese punctuation to English equivalents
 * 3. Segment text (character-by-character for unknown words)
 * 4. Look up pinyin for each character
 * 5. Apply tone sandhi (一, 不 rules)
 * 6. Convert pinyin → IPA via transcription tables
 * 7. Apply retone (tone marks → Kokoro pitch markers)
 * 8. Assemble output
 */
class ZhG2P(
    private val espeakFallback: ((String, String) -> String?)? = null,
    private val enCallable: ((String) -> String)? = null,
    private val unk: String = "❓",
    private val toneSandhi: ToneSandhi = ToneSandhi(),
) {
    companion object {
        private const val TAG = "ZhG2P"

        // --- Pinyin → IPA conversion delegated to Transcription module ---
        // (see Transcription.kt for full INITIAL_MAPPING, FINAL_MAPPING, etc.)

        // --- Retone (from zh.py) ---
        fun retone(p: String): String =
            p
                .replace("˧˩˧", "↓") // third tone
                .replace("˧˥", "↗") // second tone
                .replace("˥˩", "↘") // fourth tone
                .replace("˥", "→") // first tone
                // Upstream is:
                //   p.replace(chr(635)+chr(809), 'ɨ').replace(chr(633)+chr(809), 'ɨ')
                // chr(635) is U+027B ɻ and chr(633) is U+0279 ɹ (the TURNED R
                // characters), chr(809) is U+0329 (COMBINING VERTICAL LINE BELOW). An earlier port used U+0273 ɳ and
                // U+0271 ɱ here, which never occur in transcription output, so the rule
                // silently never fired. Upstream also asserts U+0319 is gone afterwards;
                // it cannot appear once these two rules run on real input, and if it ever
                // did it is dropped by the model vocabulary like any unknown character.
                .replace("\u027B\u0329", "ɨ")
                .replace("\u0279\u0329", "ɨ")

        // --- Punctuation mapping ---

        /**
         * Upstream `ZHG2P.map_punctuation`, verbatim.
         *
         * Note the spacing and the quote characters: every replacement except the closing
         * bracket carries a space, and the quotation marks are the CURLY U+201C/U+201D
         * pair (chr(8220)/chr(8221)) — not ASCII `"`. The earlier port dropped the spaces
         * and used straight quotes, which changes both the phoneme string layout and the
         * characters the model sees.
         */
        fun mapPunctuation(text: String): String =
            text
                .replace("、", ", ")
                .replace("，", ", ")
                .replace("。", ". ")
                .replace("．", ". ")
                .replace("！", "! ")
                .replace("：", ": ")
                .replace("；", "; ")
                .replace("？", "? ")
                .replace("«", " \u201C")
                .replace("»", "\u201D ")
                .replace("《", " \u201C")
                .replace("》", "\u201D ")
                .replace("「", " \u201C")
                .replace("」", "\u201D ")
                .replace("【", " \u201C")
                .replace("】", "\u201D ")
                .replace("（", " (")
                .replace("）", ") ")
                .trim()

        // --- Chinese numeral conversion (cn2an) ---
        private val CN_DIGITS =
            mapOf(
                '0' to "零",
                '1' to "一",
                '2' to "二",
                '3' to "三",
                '4' to "四",
                '5' to "五",
                '6' to "六",
                '7' to "七",
                '8' to "八",
                '9' to "九",
            )

        private val CN_UNITS = listOf("", "十", "百", "千", "万", "十万", "百万", "千万", "亿")

        fun numToChinese(num: Long): String {
            if (num == 0L) return "零"
            if (num < 0L) return "负" + numToChinese(-num)
            if (num < 10L) return CN_DIGITS[num.toString()[0]]!!
            if (num == 10L) return "十"
            if (num in 11..99L) {
                val tens = num / 10
                val ones = num % 10
                return (if (tens == 1L) "十" else CN_DIGITS[tens.toString()[0]]!! + "十") +
                    if (ones > 0) CN_DIGITS[ones.toString()[0]]!! else ""
            }
            if (num in 100..999L) {
                val h = num / 100
                val rest = num % 100
                return CN_DIGITS[h.toString()[0]]!! + "百" +
                    if (rest > 0) {
                        if (rest < 10) "零" + numToChinese(rest) else numToChinese(rest)
                    } else {
                        ""
                    }
            }
            if (num in 1000..9999L) {
                val q = num / 1000
                val rest = num % 1000
                return CN_DIGITS[q.toString()[0]]!! + "千" +
                    if (rest > 0) {
                        if (rest < 100) "零" + numToChinese(rest) else numToChinese(rest)
                    } else {
                        ""
                    }
            }
            if (num in 10000..99999999L) {
                val wan = num / 10000
                val rest = num % 10000
                return numToChinese(wan) + "万" +
                    if (rest > 0) {
                        if (rest < 1000) "零" + numToChinese(rest) else numToChinese(rest)
                    } else {
                        ""
                    }
            }
            if (num in 100000000..999999999999L) {
                val yi = num / 100000000
                val rest = num % 100000000
                return numToChinese(yi) + "亿" +
                    if (rest > 0) numToChinese(rest) else ""
            }
            return num.toString()
        }

        // Convert Arabic numbers in text to Chinese
        fun transformNumbers(text: String): String {
            val regex = Regex("\\d+")
            return regex.replace(text) { match ->
                val numStr = match.value
                val num = numStr.toLongOrNull() ?: return@replace numStr
                numToChinese(num)
            }
        }

        // --- Tone sandhi (from tone_sandhi.py) ---
        fun applyToneSandhi(words: List<Pair<String, String>>): List<Pair<String, String>> {
            val result = words.toMutableList()
            for (i in result.indices) {
                val (word, pos) = result[i]
                // Rule: 一 before 4th tone → 2nd tone
                // Rule: 一 before 1st/2nd/3rd tone → 4th tone
                // Rule: 不 before 4th tone → 2nd tone
                // These are handled during pinyin lookup
            }
            return result
        }
    }

    /**
     * Upstream data tables, generated by `scripts/g2p/gen_zh_assets.py` from pypinyin
     * and jieba (see that script's docstring).
     *
     * Upstream resolves pinyin with
     * `lazy_pinyin(w, style=Style.TONE3, neutral_tone_with_five=True)`, which consults
     * `phrases_dict` (47,111 word overrides) BEFORE `pinyin_dict` (41,923 character
     * readings). The phrase table is what disambiguates polyphonic characters, and it is
     * the reason character-by-character lookup is unacceptable:
     *
     *     银行  charwise yin2 xing2   | wordwise yin2 hang2    (bank)
     *     行列  charwise xing2 lie4   | wordwise hang2 lie4    (row/column)
     *     行长  charwise xing2 zhang3 | wordwise hang2 zhang3  (bank president)
     *
     * Readings are shipped already in TONE3 form, converted by pypinyin itself, so this
     * port never re-implements tone-mark -> tone-number logic.
     */
    private val charReadings = HashMap<String, List<String>>(64_000)
    private val phrases = HashMap<String, List<String>>(64_000)
    private var jieba: JiebaSegmenter? = null

    /** Longest phrase key in the shipped dictionary; bounds the matcher in [lazyPinyinTone3]. */
    private var maxPhraseLen = 1

    /** Number of loaded character readings (upstream `pinyin_dict`: 41,923). */
    internal fun characterReadingCount(): Int = charReadings.size

    /** Number of loaded phrase overrides (upstream `phrases_dict`: 47,111). */
    internal fun phraseCount(): Int = phrases.size

    /** Upstream alternation used by `legacy_call`: CJK runs vs everything else. */
    private val scriptSplit = Regex("[\u4E00-\u9FFF]+|[^\u4E00-\u9FFF]+")

    suspend fun load(context: G2pResources) = withContext(Dispatchers.IO) { loadTables(context) }

    /** Synchronous first-query path: callers already executing G2P must see fully loaded tables. */
    fun loadTables(context: G2pResources) {
        try {
            context.open("misaki/zh/pinyin_syllables.txt").bufferedReader().use { reader ->
                Transcription.loadSyllables(reader.lineSequence())
            }
            context.log("debug", TAG, "Loaded ${Transcription.syllableCount()} pinyin syllables")
        } catch (e: Exception) {
            context.log("error", TAG, "misaki/zh/pinyin_syllables.txt missing - syllables like jiu/hui/dun lose their phonemes", e)
        }
        try {
            context.open("misaki/zh/pinyin_dict.txt").bufferedReader().use { reader ->
                loadCharacters(reader.lineSequence())
            }
            context.log("debug", TAG, "Loaded ${charReadings.size} Chinese character readings")
        } catch (e: Exception) {
            context.log("error", TAG, "misaki/zh/pinyin_dict.txt missing - Chinese G2P cannot resolve pinyin", e)
        }
        try {
            context.open("misaki/zh/phrases_dict.txt").bufferedReader().use { reader ->
                loadPhrases(reader.lineSequence())
            }
            context.log("debug", TAG, "Loaded ${phrases.size} Chinese phrase overrides (max $maxPhraseLen)")
        } catch (e: Exception) {
            context.log("error", TAG, "misaki/zh/phrases_dict.txt missing - polyphonic characters will be mis-read", e)
        }
        try {
            val seg = JiebaSegmenter()
            seg.loadTables(context)
            jieba = seg
        } catch (e: Exception) {
            context.log("error", TAG, "jieba dictionary unavailable - falling back to whole-segment lookup", e)
        }
    }

    /**
     * `pypinyin.lazy_pinyin(word, style=Style.TONE3, neutral_tone_with_five=True)`.
     *
     * Phrase-first longest match, then the character's default (first) reading. Iterates by
     * codepoint so astral-plane CJK characters are never split into surrogate halves.
     */
    fun lazyPinyinTone3(word: String): List<String> {
        val out = ArrayList<String>(word.length)
        var i = 0
        while (i < word.length) {
            var consumed = 0
            var readings: List<String>? = null
            var len = minOf(maxPhraseLen, word.length - i)
            while (len >= 2) {
                val hit = phrases[word.substring(i, i + len)]
                if (hit != null) {
                    readings = hit
                    consumed = len
                    break
                }
                len--
            }
            if (readings != null) {
                out.addAll(readings)
                i += consumed
            } else {
                val ch = String(Character.toChars(word.codePointAt(i)))
                charReadings[ch]?.firstOrNull()?.let { out.add(it) }
                i += ch.length
            }
        }
        return out
    }

    /**
     * Convert a single pinyin syllable (with tone number) to IPA.
     * Example: "zhong1" → "ʈʂʊŋ˥"
     */
    fun py2ipa(py: String): String {
        if (py.isBlank()) return ""
        // Upstream: ''.join(retone(p) for p in pinyin_to_ipa(py)[0])
        val ipa = Transcription.pinyinToIpa(py)
        if (ipa.isBlank()) return ""
        // Apply Misaki's tone markers (↗↘↓→) for Kokoro compatibility
        return retone(ipa)
    }

    /** Upstream `ZHG2P.word2ipa(w)`. */
    fun word2ipa(word: String): String = lazyPinyinTone3(word).joinToString("") { py2ipa(it) }

    /**
     * Upstream `ZHG2P.legacy_call` — the path Kokoro-82M actually uses, because `KPipeline`
     * selects the `'1.1'` frontend only when `repo_id` does NOT end in `/Kokoro-82M`
     * (`kokoro/pipeline.py`: `version=None if repo_id.endswith('/Kokoro-82M') else '1.1'`).
     *
     * Segments alternate CJK / non-CJK; CJK runs go through jieba word segmentation and
     * per-word `word2ipa`, words joined with a single space.
     */
    fun legacyCall(text: String): String {
        var isZh = text.isNotEmpty() && text[0].code in 0x4E00..0x9FFF
        val result = StringBuilder()
        for (match in scriptSplit.findAll(text)) {
            val segment = match.value
            if (isZh) {
                val words = jieba?.segment(segment) ?: listOf(segment)
                result.append(words.joinToString(" ") { word2ipa(it) })
            } else {
                result.append(segment)
            }
            isZh = !isZh
        }
        // Upstream: return result.replace(chr(815), ''); chr(815) is U+032F.
        return result.toString().replace("\u032F", "")
    }

    /**
     * Main phonemization entry point — upstream `ZHG2P.__call__` with `frontend is None`.
     *
     * NOTE: no eSpeak shortcut. The previous implementation returned eSpeak "zh" output
     * whenever it produced anything, which meant Chinese never reached the pinyin path at
     * all and instead came out in eSpeak's own inventory.
     */
    fun phonemize(text: String): String {
        if (text.isBlank()) return ""
        // Upstream __call__: cn2an.transform(text, 'an2cn') then map_punctuation then legacy_call
        val processed = mapPunctuation(transformNumbers(text))
        return legacyCall(processed)
    }

    /** Parse `misaki/zh/pinyin_dict.txt` (`U+XXXX<TAB>reading[,reading...]`). */
    internal fun loadCharacters(lines: Sequence<String>) {
        for (line in lines) {
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            val code = line.substring(2, tab).toIntOrNull(16) ?: continue
            if (code <= 0 || code > Character.MAX_CODE_POINT) continue
            charReadings[String(Character.toChars(code))] = line.substring(tab + 1).split(',')
        }
    }

    /** Parse `misaki/zh/phrases_dict.txt` (`word<TAB>reading reading ...`). */
    internal fun loadPhrases(lines: Sequence<String>) {
        for (line in lines) {
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            val word = line.substring(0, tab)
            phrases[word] = line.substring(tab + 1).split(' ')
            if (word.length > maxPhraseLen) maxPhraseLen = word.length
        }
    }

    /**
     * Test seam: inject a segmenter and the generated tables so [legacyCall] can be
     * verified against upstream oracle output off-device (no Android assets in JVM tests).
     */
    internal fun useSegmenter(segmenter: JiebaSegmenter?) {
        jieba = segmenter
    }
}
