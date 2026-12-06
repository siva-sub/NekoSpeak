package com.nekospeak.tts.engine.misaki

import java.text.Normalizer

/**
 * Faithful port of upstream Misaki's Japanese G2P: `misaki/ja.py` + `misaki/cutlet.py`
 * + `misaki/num2kana.py`, misaki @ fba1236595f2d2bf21d414ba6e57d25256afada3.
 *
 * Kokoro's `KPipeline` constructs `ja.JAG2P()` with no arguments, and `JAG2P`'s default
 * `version` is `'cutlet'`, so Kokoro's Japanese voices go through `cutlet.Cutlet`, NOT the
 * `pyopenjtalk.run_frontend` branch. This class reproduces the Cutlet path.
 *
 * Pipeline (cutlet.py `__call__`):
 * 1. [normalizeText] (`_normalize_text`): wave-dash ranges, Katakana Phonetic Extensions,
 *    NFKC, `mojimoji.zen_to_han(kana=False)`, `mojimoji.han_to_zen(digit=False, ascii=False)`,
 *    and digit runs through [Num2Kana].
 * 2. [tag]: build `(surface, hira, char_type)` words.
 * 3. [romajiTokens] (`_romaji_tokens`): regroup by char_type and greedy longest-prefix
 *    match against `JA_WORDS` (`assets/ja_words.txt`, 147,571 entries).
 * 4. [romajiWord] (`_romaji_word` + `_get_single_mapping`): map kana -> phonemes using
 *    [CutletTables.HEPBURN].
 * 5. cutlet's punctuation spacing + whitespace/ʔ cleanup regex.
 *
 * ## Tokenizer substitution (the one intentional deviation)
 * Upstream Cutlet tokenizes with MeCab/unidic (`fugashi.Tagger()`) and then regroups the
 * MeCab tokens by a greedy longest-prefix search over `JA_WORDS`. **`JA_WORDS` is not a
 * morphological analyzer**: measured against upstream, it contains きって / って / きゃ /
 * きょう but NOT とうきょう / しんぶん / まんが / がっこう, so cutlet mostly keeps the written
 * kana as-is and only re-merges when a small built-in word list matches. [tag] therefore
 * replaces MeCab with a MeCab-free segmenter built on the same `JA_WORDS` list, and no
 * unidic dictionary is shipped: each maximal kana run is split by greedy longest-prefix
 * over `JA_WORDS`, with the unmatched remainder kept whole; maximal ASCII-alnum runs become
 * one word; whitespace is dropped; every other char becomes a symbol word. Because cutlet's
 * `_romaji_tokens` regroups a char-type run by the same greedy `JA_WORDS` search, the two
 * agree whenever the whole kana run decomposes into `JA_WORDS` entries.
 *
 * ## What this port does NOT reproduce (see JaG2PParityTest)
 * MeCab's *lexical readings*. Cutlet reads the pronunciation from MeCab, so:
 *  - kanji readings (`世界` -> せかい) require the unidic dictionary and are unavailable;
 *  - lexical long vowels (`がっこう` -> がっこー, `せんせい` -> せんせー) are unavailable;
 *  - particle readings (`は` -> わ, `へ` -> え) are unavailable;
 *  - MeCab's morpheme splits of out-of-dictionary kana (`ねこ` -> ね/こ) are unavailable.
 * Those fall back to the OpenJTalk JNI path in `Phonemizer`. This port is byte-exact with
 * upstream for kana/ASCII/punctuation inputs whose unidic reading equals the written kana.
 */
class JaG2P {
    private data class Word(
        val surface: String,
        val hira: String,
        val charType: Int,
    )

    private data class RToken(
        var roma: String,
        var space: Boolean,
    )

    private var jaWords: Set<String> = emptySet()
    private var maxWordLength: Int = 0

    /** Number of loaded `JA_WORDS` entries (0 until a dictionary is loaded). */
    fun wordCount(): Int = jaWords.size

    /** Load `JA_WORDS` from Android assets (`ja_words.txt`). */
    fun loadDictionary(context: G2pResources) {
        if (jaWords.isNotEmpty()) return
        try {
            context.open("ja_words.txt").bufferedReader().use { reader ->
                val count = loadDictionary(reader.lineSequence())
                context.log("debug", TAG, "Loaded $count JA_WORDS entries (max length $maxWordLength)")
            }
        } catch (e: Exception) {
            context.log("warn", TAG, "ja_words.txt not found in assets; greedy JA_WORDS grouping disabled", e)
        }
    }

    /** Load `JA_WORDS` from an arbitrary line source. Returns the entry count. */
    fun loadDictionary(lines: Sequence<String>): Int {
        val words = HashSet<String>()
        var maxLen = 0
        for (line in lines) {
            val w = line.trim()
            if (w.isEmpty()) continue
            words.add(w)
            if (w.length > maxLen) maxLen = w.length
        }
        jaWords = words
        maxWordLength = maxLen
        return words.size
    }

    /** cutlet `_normalize_text` — see class doc. Public for parity testing. */
    fun normalizeText(text: String): String {
        // wave dash range: [〜～](?=\d) -> から
        var t = WAVE_DASH_BEFORE_DIGIT.replace(text, "から")
        // Katakana Phonetic Extensions -> plain katakana (cutlet.cc _normalize_text)
        for (cp in CutletTables.KATAKANA_PHONETIC_EXTENSIONS.keys) {
            val replacement = CutletTables.KATAKANA_PHONETIC_EXTENSIONS.getValue(cp)
            if (t.contains(cp)) t = t.replace(cp, replacement)
        }
        // Unicode NFKC
        t = Normalizer.normalize(t, Normalizer.Form.NFKC)
        // full-width alphanumerics -> half-width
        t = zenToHan(t)
        // half-width katakana -> full-width
        t = hanToZen(t)
        // digit runs -> kana via Num2Kana.Convert, prefixed with a space
        val sb = StringBuilder()
        var i = 0
        while (i < t.length) {
            val c = t[i]
            if (c.isDigit()) {
                val start = i
                while (i < t.length && t[i].isDigit()) i++
                sb.append(' ')
                sb.append(numToKana(t.substring(start, i)))
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    /** cutlet `_romaji_tokens` + `_romaji_word` applied to [normalizeText]'s output. */
    fun phonemize(text: String): String {
        if (text.isEmpty()) return ""
        val normalized = normalizeText(text)
        val groups = romajiTokens(tag(normalized))
        val out = ArrayList<RToken>(groups.size)
        for (w in groups) {
            val previous = out.lastOrNull()
            val roma = romajiWord(w)
            val tok = RToken(roma, false)
            if (w.surface in "\u300C\u300E\u00AB" || roma in "([") {
                previous?.space = true
            } else if (w.surface in "\u300D\u300F\u00BB" || roma in "]).,?!:") {
                previous?.space = false
                tok.space = true
            } else if (roma == " ") {
                tok.space = false
            } else {
                tok.space = true
            }
            out.add(tok)
        }
        for (tok in out) {
            tok.roma = tok.roma.replace("っ", "")
        }
        val sb = StringBuilder()
        for (tok in out) {
            sb.append(tok.roma)
            if (tok.space) sb.append(' ')
        }
        var ps = WHITESPACE_RUN.replace(sb.toString().trim(), " ")
        ps = ps.replace("(", "\u00AB").replace(")", "\u00BB")
        ps = SOKUON_SPACE.replace(ps, "")
        return ps
    }

    // --- tokenizer (MeCab substitute; see class doc) ---

    private fun tag(text: String): List<Word> {
        val words = ArrayList<Word>()
        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            when {
                c.isWhitespace() -> {
                    i++
                }

                isKana(c) -> {
                    var z = i
                    while (z < n && isKana(text[z])) z++
                    val run = text.substring(i, z)
                    val match = longestPrefix(run)
                    if (match == 0) {
                        words.add(Word(run, kataToHira(run), CHAR_TYPE_HIRAGANA))
                        i = z
                    } else {
                        val head = run.substring(0, match)
                        words.add(Word(head, kataToHira(head), CHAR_TYPE_HIRAGANA))
                        i += match
                    }
                }

                c.code < 0x80 && c.isLetterOrDigit() -> {
                    var z = i
                    while (z < n && text[z].code < 0x80 && text[z].isLetterOrDigit()) z++
                    val run = text.substring(i, z)
                    words.add(Word(run, run, CHAR_TYPE_HIRAGANA))
                    i = z
                }

                else -> {
                    words.add(Word(c.toString(), "*", CHAR_TYPE_HIRAGANA))
                    i++
                }
            }
        }
        return words
    }

    private fun romajiTokens(words: List<Word>): List<Word> {
        val groups = ArrayList<Word>()
        var i = 0
        while (i < words.size) {
            var z = i + 1
            while (z < words.size && words[z].charType == words[i].charType) z++
            var best = 0
            val prefix = StringBuilder()
            var k = i
            while (k < z) {
                prefix.append(words[k].surface)
                if (prefix.length > maxWordLength) break
                if (prefix.toString() in jaWords) best = k + 1
                k++
            }
            if (best == 0) {
                groups.add(words[i])
                i++
            } else {
                val surface = StringBuilder()
                val hira = StringBuilder()
                for (m in i until best) {
                    surface.append(words[m].surface)
                    hira.append(words[m].hira)
                }
                groups.add(Word(surface.toString(), hira.toString(), words[i].charType))
                i = best
            }
        }
        return groups
    }

    /** Longest prefix of [run] that is a `JA_WORDS` entry, capped at the longest entry. */
    private fun longestPrefix(run: String): Int {
        var best = 0
        val limit = minOf(run.length, maxWordLength)
        for (length in 1..limit) {
            if (run.substring(0, length) in jaWords) best = length
        }
        return best
    }

    private fun romajiWord(word: Word): String {
        val surface = word.surface
        if (surface.all { it.code < 0x80 }) return surface
        if (word.charType == CHAR_TYPE_SYMBOL) {
            val sb = StringBuilder()
            for (c in surface) sb.append(CutletTables.HEPBURN[c.toString()] ?: c.toString())
            return sb.toString()
        }
        if (word.charType != CHAR_TYPE_HIRAGANA) return ""
        val hira = word.hira
        val sb = StringBuilder(hira.length * 2)
        for (ki in hira.indices) {
            val kk = hira[ki]
            val pk = if (ki > 0) hira[ki - 1] else null
            val nk = if (ki < hira.length - 1) hira[ki + 1] else null
            sb.append(getSingleMapping(pk, kk, nk))
        }
        return sb.toString()
    }

    /** cutlet `_get_single_mapping`. */
    private fun getSingleMapping(
        pk: Char?,
        kk: Char,
        nk: Char?,
    ): String {
        if (CutletTables.ODORI.indexOf(kk) >= 0) {
            if ("\u309D\u30FD".indexOf(kk) >= 0) return pk?.toString() ?: ""
            if ("\u309E\u30FE".indexOf(kk) >= 0) {
                val prev = pk ?: return ""
                val voiced = addDakuten(prev) ?: return ""
                return CutletTables.HEPBURN[voiced.toString()] ?: ""
            }
            return ""
        }
        if (pk != null && CutletTables.HEPBURN.containsKey("$pk$kk")) {
            return CutletTables.HEPBURN.getValue("$pk$kk")
        }
        if (nk != null && CutletTables.HEPBURN.containsKey("$kk$nk")) return ""
        if (nk != null && CutletTables.SUTEGANA.indexOf(nk) >= 0) {
            if (kk == 'っ') return ""
            val base = CutletTables.HEPBURN[kk.toString()] ?: return ""
            return base.dropLast(1) + (CutletTables.HEPBURN[nk.toString()] ?: "")
        }
        if (CutletTables.SUTEGANA.indexOf(kk) >= 0) return ""
        if (kk == 'ー') return "ː"
        if (kk == 'っ') return "ʔ"
        if (kk == 'ん') {
            val tnk = nk?.let { CutletTables.HEPBURN[it.toString()] }
            if (tnk != null && tnk.isNotEmpty()) {
                val first = tnk[0]
                return when {
                    first in "mpb" -> "m"
                    first in "k\u0261" -> "\u014B"
                    tnk.startsWith("\u0272") || tnk.startsWith("\u02A8") || tnk.startsWith("\u02A5") -> "\u0272"
                    first in "ntd\u027Ez" -> "n"
                    else -> "\u0274"
                }
            }
            return "\u0274"
        }
        return CutletTables.HEPBURN[kk.toString()] ?: ""
    }

    /** cutlet `add_dakuten`. */
    private fun addDakuten(kana: Char): Char? {
        val i = CutletTables.DAKUTEN_SOURCE.indexOf(kana)
        return if (i >= 0) CutletTables.DAKUTEN_TARGET[i] else null
    }

    // --- mojimoji ports ---

    /** `mojimoji.zen_to_han(text, kana=False)`. */
    private fun zenToHan(text: String): String {
        val sb = StringBuilder(text.length)
        for (c in text) sb.append(CutletTables.ZEN_TO_HAN[c] ?: c.toString())
        return sb.toString()
    }

    /** `mojimoji.han_to_zen(text, digit=False, ascii=False)`. */
    private fun hanToZen(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val next = if (i + 1 < text.length) text[i + 1] else null
            when (next) {
                '\uFF9E' -> {
                    sb.append(CutletTables.HAN_TO_ZEN_DAKUTEN[c] ?: singleHanToZen(c) + "\u309B")
                    i += 2
                }

                '\uFF9F' -> {
                    sb.append(CutletTables.HAN_TO_ZEN_HANDAKUTEN[c] ?: singleHanToZen(c) + "\u309C")
                    i += 2
                }

                else -> {
                    sb.append(singleHanToZen(c))
                    i++
                }
            }
        }
        return sb.toString()
    }

    private fun singleHanToZen(c: Char): String = CutletTables.HAN_TO_ZEN[c] ?: c.toString()

    /** jaconv.kata2hira for full-width katakana. */
    private fun kataToHira(text: String): String {
        val sb = StringBuilder(text.length)
        for (c in text) sb.append(CutletTables.KATA_TO_HIRA[c] ?: c.toString())
        return sb.toString()
    }

    /** Convert a digit string to its Japanese hiragana reading (`num2kana.Convert`). */
    fun numToKana(numStr: String): String = Num2Kana.convert(numStr)

    private fun isKana(c: Char): Boolean {
        val cp = c.code
        return (cp in 0x3041..0x3096) || // hiragana
            (cp in 0x30A1..0x30FA) || // katakana
            cp == 0x30FC || // ー
            cp == 0x309D || cp == 0x309E || // ゝゞ
            cp == 0x30FD || cp == 0x30FE // ヽヾ
    }

    companion object {
        private const val TAG = "JaG2P"

        private const val CHAR_TYPE_SYMBOL = 3
        private const val CHAR_TYPE_HIRAGANA = 6

        private val WAVE_DASH_BEFORE_DIGIT = Regex("[\u301C\uFF5E](?=\\d)")
        private val WHITESPACE_RUN = Regex("\\s+")

        // cutlet.py: re.sub(r'(?<![!",.:;?»—…”]) (?=ʔ)|(?<=ʔ) (?!["«“])', '', ps)
        private val SOKUON_SPACE =
            Regex(
                "(?<![!\",.:;?\u00BB\u2014\u2026\u201D]) (?=\u0294)|(?<=\u0294) (?![\"\u00AB\u201C])",
            )
    }
}
