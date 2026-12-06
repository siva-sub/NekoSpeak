package com.nekospeak.tts.engine.misaki

import java.io.InputStream

/**
 * Faithful Kotlin port of upstream Misaki's Korean G2P: `misaki/ko.py` -> `misaki/g2pkc/`.
 *
 * Upstream `KOG2P.__call__` returns `g2pk(text)` verbatim, where `g2pk` is the vendored
 * `g2pkc.G2p` (NOT the PyPI `g2pk` package). Its default path is
 * `G2p.__call__(descriptive=False, use_dict=True, group_vowels=False, to_syl=False)`:
 *
 *  1. idioms()          idioms.txt regex substitutions, in file order
 *  2. convert_eng()     English words -> Hangul (NLTK cmudict + loanword orthography rules)
 *  3. annotate()        MeCab POS tagging -> `/J`, `/B`, `/E`, `/P` markers
 *  4. convert_num()     Arabic numerals -> Hangul numerals
 *  5. h2j()             Hangul syllables -> canonical jamo (U+1100 block)
 *  6-8. special/table/link rules over the jamo stream
 *  9. remove `^`, return
 *
 * **Output contract.** Upstream returns DECOMPOSED JAMO (NFD), e.g. `안녕하세요` ->
 * `\u110b\u1161\u11ab\u1102\u1167\u11bc\u1112\u1161\u1109\u1166\u110b\u116d`, never IPA and
 * never composed syllables. The parity test pins that byte-for-byte; use [KoJamoIpa] if the
 * engine needs an IPA adapter (that adapter is app-side, not upstream behaviour).
 *
 * **The one deliberate deviation: `annotate`.** Upstream attaches POS tags with MeCab
 * (`mecab-ko`). Android has no mecab-ko dictionary or binding, so [annotate] is a rule-based
 * substitute covering the ONLY tags that survive to affect the default (non-descriptive)
 * output:
 *  - `/B` (bound noun): decides sino vs native numerals in `convert_num` by delimiting the noun.
 *  - `/P` (verb/adjective stem batchim): drives rieulgiyeok / rieulbieub / verb_nieun.
 *  `/J`, `/E` and the descriptive-only `ye` / `vowel_ui` branches are no-ops here. The
 *  heuristic is validated against upstream's MeCab path in `KoG2PParityTest`; the residual
 *  divergence class (noun forms that look like stem+ending, e.g. `밝기`) is documented there.
 *
 * Tables come from [KoG2PData], generated from upstream by `scripts/g2p/gen_ko_kotlin_data.py`.
 */
class KoG2P {
    companion object {
        private const val TAG = "KoG2P"

        /** Single-syllable verbal endings that license the `/P` rule (see [annotate]). */
        private val VERBAL_ENDINGS =
            setOf(
                "고",
                "게",
                "거",
                "겠",
                "긴",
                "곤",
                "구",
                "기",
                "다",
                "더",
                "되",
                "답",
                "데",
                "서",
                "세",
                "소",
                "시",
                "실",
                "십",
                "습",
                "지",
                "잖",
                "진",
                "죠",
                "줘",
                "졌",
                "져",
            )

        /**
         * Verb/adjective stems with a `/P` coda, derived by running upstream's MeCab over
         * candidate dictionary forms. Used only by [annotate].
         */
        private val P_STEMS =
            listOf(
                "갉",
                "감",
                "굶",
                "긁",
                "끼얹",
                "남",
                "넓",
                "늙",
                "담",
                "맑",
                "묽",
                "밝",
                "밟",
                "붉",
                "삶",
                "신",
                "심",
                "앉",
                "얹",
                "옭",
                "옮",
                "읽",
                "젊",
                "짧",
                "핥",
                "훑",
            )

        /** Particles that terminate a bound-noun token (see [annotate]). */
        private val PARTICLES =
            setOf(
                "에",
                "를",
                "을",
                "이",
                "가",
                "은",
                "는",
                "도",
                "만",
                "로",
                "으로",
                "와",
                "과",
                "의",
                "에서",
                "에게",
                "한테",
                "부터",
                "까지",
                "이나",
                "나",
                "라도",
                "밖에",
                "뿐",
                "만큼",
                "처럼",
                "보다",
                "마다",
                "조차",
                "커녕",
                "이고",
                "이며",
                "이면",
                "이라",
                "이라도",
                "이라는",
            )

        /** Derivational suffixes that let a bound noun stay a standalone token. */
        private val BOUND_SUFFIXES = setOf("째", "짜리", "등", "쯤", "씩", "가량", "여", "어치")

        private val SHORT_VOWELS = listOf("AE", "AH", "AX", "EH", "IH", "IX", "UH")
        private const val VOWELS = "AEIOUY"
        private const val CONSONANTS = "BCDFGHJKLMNPQRSTVWXZ"
        private const val SYLLABLE_FINAL_OR_CONSONANTS = "\$BCDFGHJKLMNPQRSTVWXZ"

        private val HANGUL_RANGE = Regex("[\\u1100-\\u11FF]")

        /** Upstream `g2pk`: `inp = re.sub("/[PJEB]", "", inp)` after the special rules. */
        private val TAG_REMOVAL = Regex("/[PJEB]")

        /** Upstream `numerals.convert_num` token regex: number + optional (space+)noun (+`/B`). */
        private val NUM_TOKEN = Regex("([0-9][0-9,]*)( ?[\\uAC00-\\uD7A3]+)?(?:/B)?")

        /**
         * `special.py` rules, compiled once. Patterns/replacements come pre-translated to
         * java.util.regex syntax by [KoG2PData] (`\1` -> `$1`, `\W` -> `[^\p{L}\p{N}_]`).
         */
        private val SPECIAL: List<Pair<Regex, String>> =
            KoG2PData.SPECIAL_RULES.map { Regex(it.first) to it.second }

        /** `utils.parse_table()` rules, compiled once. */
        private val TABLE: List<Pair<Regex, String>> =
            KoG2PData.TABLE.map { Regex(it.first) to it.second }

        /** `numerals.BOUND_NOUNS` split on whitespace. */
        private val BOUND_NOUN_SET: Set<String> =
            KoG2PData.BOUND_NOUNS
                .split(Regex("\\s+"))
                .filter { it.isNotEmpty() }
                .toSet()

        /** `/P` coda jamo (U+11xx) as a set. */
        private val P_CODA_SET: Set<String> = KoG2PData.P_CODA.map { it.toString() }.toSet()

        private fun h2j(syllable: Char): String {
            val code = syllable.code
            if (code < 0xAC00 || code > 0xD7A3) return syllable.toString()
            val rem = code - 0xAC00
            val tail = rem % 28
            val vowel = 1 + ((rem - tail) % 588) / 28
            val lead = 1 + rem / 588
            val sb = StringBuilder(3)
            sb.append((lead + 0x10FF).toChar())
            sb.append((vowel + 0x1160).toChar())
            if (tail != 0) sb.append((tail + 0x11A7).toChar())
            return sb.toString()
        }

        private fun h2j(text: String): String {
            val sb = StringBuilder(text.length * 2)
            for (ch in text) sb.append(h2j(ch))
            return sb.toString()
        }

        /** `jamo.j2h`: offset arithmetic, identical to upstream `_jamo_to_hangul_char`. */
        private fun j2h(
            lead: Char,
            vowel: Char,
            tail: Char?,
        ): Char {
            val leadIdx = lead.code - 0x10FF
            val vowelIdx = vowel.code - 0x1160
            val tailIdx = if (tail != null) tail.code - 0x11A7 else 0
            return (tailIdx + (vowelIdx - 1) * 28 + (leadIdx - 1) * 588 + 44032).toChar()
        }

        private val COMPOSE_PLACEHOLDER =
            Regex("(^|[^\\u1100-\\u1112])([\\u1161-\\u1175])")
        private const val COMPOSE_PLACEHOLDER_REPL = "\$1\u110b\$2"
        private val COMPOSE_CVC = Regex("[\\u1100-\\u1112][\\u1161-\\u1175][\\u11A8-\\u11C2]")
        private val COMPOSE_CV = Regex("[\\u1100-\\u1112][\\u1161-\\u1175]")

        /** `utils.compose()`: reassemble jamo runs into Hangul syllables (used by english.py). */
        fun compose(letters: String): String {
            var s = COMPOSE_PLACEHOLDER.replace(letters, COMPOSE_PLACEHOLDER_REPL)
            for (syl in COMPOSE_CVC.findAll(s).map { it.value }.toSet()) {
                s = s.replace(syl, j2h(syl[0], syl[1], syl[2]).toString())
            }
            for (syl in COMPOSE_CV.findAll(s).map { it.value }.toSet()) {
                s = s.replace(syl, j2h(syl[0], syl[1], null).toString())
            }
            return s
        }

        /** `utils.reconstruct()`: glide merges applied to the raw English jamo stream. */
        fun reconstruct(string: String): String {
            var s = string
            for ((from, to) in KoG2PData.RECONSTRUCT_PAIRS) s = s.replace(from, to)
            return s
        }

        /** `utils.adjust()`: normalise an ARPAbet pronunciation before the loanword rules. */
        fun adjust(arpabets: List<String>): List<String> {
            var s = " " + arpabets.joinToString(" ") + " \$"
            s = Regex("\\d").replace(s, "")
            s = s.replace(" T S ", " TS ")
            s = s.replace(" D Z ", " DZ ")
            s = s.replace(" AW ER ", " AWER ")
            s = s.replace(" IH R \$", " IH ER ")
            s = s.replace(" EH R \$", " EH ER ")
            s = s.replace(" \$", "")
            return s.trim('$', ' ').split(Regex("\\s+")).filter { it.isNotEmpty() }
        }

        private fun toChoseong(arpabet: String) = KoG2PData.TO_CHOSEONG[arpabet] ?: arpabet

        private fun toJungseong(arpabet: String) = KoG2PData.TO_JUNGSEONG[arpabet] ?: arpabet

        private fun toJongseong(arpabet: String) = KoG2PData.TO_JONGSEONG[arpabet] ?: arpabet

        private fun codaOf(ch: Char): String {
            val idx = ch.code - 0xAC00
            if (idx < 0 || idx >= 11172) return ""
            val jong = idx % 28
            return if (jong == 0) "" else KoG2PData.JONGSEONGS[jong].toString()
        }
    }

    private var idioms: List<Pair<String, String>> = emptyList()
    private var cmu: Map<String, List<String>> = emptyMap()

    /** True once idioms and cmudict have been supplied. */
    val isLoaded: Boolean get() = idioms.isNotEmpty() && cmu.isNotEmpty()

    /** Number of `idioms.txt` substitutions loaded (upstream: 355). */
    val idiomRuleCount: Int get() = idioms.size

    /** Number of `parse_table()` rules (upstream: 401). */
    val tableRuleCount: Int get() = TABLE.size

    /** Number of `special.py` rules (upstream non-descriptive path: 37). */
    val specialRuleCount: Int get() = SPECIAL.size

    /** Number of cmudict entries loaded (upstream nltk cmudict pure-alpha words: 115533). */
    val cmuEntryCount: Int get() = cmu.size

    /** App entry point: load the vendored g2pkc assets (table.csv is compiled into [KoG2PData]). */
    fun load(open: (String) -> InputStream) {
        open("misaki/g2pkc/idioms.txt").bufferedReader().useLines(::loadIdioms)
        open("misaki/g2pkc/cmudict.tsv").bufferedReader().useLines(::loadCmu)
    }

    /** `idioms()`: each file line is `pattern===replacement`, `#` starts a comment. */
    fun loadIdioms(lines: Sequence<String>) {
        val out = mutableListOf<Pair<String, String>>()
        for (raw in lines) {
            val line = raw.substringBefore('#').trimEnd('\n')
            if (!line.contains("===")) continue
            val parts = line.split("===")
            if (parts.size != 2) continue
            out.add(parts[0] to parts[1])
        }
        idioms = out
    }

    /** Full NLTK cmudict (first pronunciation per word), `word<TAB>PH PH ...`. */
    fun loadCmu(lines: Sequence<String>) {
        val out = HashMap<String, List<String>>()
        for (line in lines) {
            val tab = line.indexOf('\t')
            if (tab < 0) continue
            val word = line.substring(0, tab)
            val phonemes = line.substring(tab + 1).trim()
            if (phonemes.isEmpty()) continue
            out.putIfAbsent(word, phonemes.split(" "))
        }
        cmu = out
    }

    /**
     * Upstream `G2p.__call__` with misaki's default arguments. Returns decomposed jamo (NFD).
     */
    fun phonemize(text: String): String {
        if (text.isEmpty()) return ""

        var s = applyIdioms(text)
        s = convertEng(s)
        s = annotate(s)
        s = convertNum(s)

        var inp = h2j(s)
        for ((re, replacement) in SPECIAL) inp = re.replace(inp, replacement)
        inp = TAG_REMOVAL.replace(inp, "")
        for ((re, replacement) in TABLE) inp = re.replace(inp, replacement)
        for ((from, to) in KoG2PData.LINK1) inp = inp.replace(from, to)
        for ((from, to) in KoG2PData.LINK2) inp = inp.replace(from, to)
        for ((from, to) in KoG2PData.LINK4) inp = inp.replace(from, to)
        return inp.replace("^", "")
    }

    private fun applyIdioms(text: String): String {
        var out = text
        for ((from, to) in idioms) out = out.replace(from, to)
        return out
    }

    // ------------------------------------------------------------------------------------
    // Step 3 (deviation): rule-based annotate
    // ------------------------------------------------------------------------------------

    /**
     * Rule-based stand-in for upstream `utils.annotate()` (MeCab). Emits only the tags that
     * affect the non-descriptive path: `/B` after a bound noun that follows a number, and
     * `/P` after a verb/adjective stem whose coda is in [KoG2PData.P_CODA].
     */
    private fun annotate(string: String): String {
        val withBound = tagBoundNouns(string)
        return tagPredicateStems(withBound)
    }

    private fun tagBoundNouns(input: String): String {
        val bn = BOUND_NOUN_SET.sortedByDescending { it.length }
        val sb = StringBuilder(input.length + 8)
        var i = 0
        while (i < input.length) {
            if (input[i] in '0'..'9') {
                var j = i + 1
                while (j < input.length && (input[j] in '0'..'9' || input[j] == ',')) j++
                var k = j
                if (k < input.length && input[k] == ' ') k++
                var m = k
                while (m < input.length && input[m].code in 0xAC00..0xD7A3) m++
                val rest = input.substring(k, m)
                if (rest.isNotEmpty()) {
                    for (b in bn) {
                        if (rest.startsWith(b)) {
                            val rem = rest.substring(b.length)
                            if (isTokenBoundary(rem)) {
                                sb.append(input, i, j) // number
                                sb.append(input, j, k) // optional space
                                sb.append(b).append("/B").append(rem)
                                i = m
                            }
                            break
                        }
                    }
                    if (i == m) continue
                }
            }
            sb.append(input[i])
            i++
        }
        return sb.toString()
    }

    private fun isTokenBoundary(rem: String): Boolean {
        if (rem.isEmpty()) return true
        if (rem in PARTICLES || rem in BOUND_SUFFIXES) return true
        return PARTICLES.any { rem.startsWith(it) } || BOUND_SUFFIXES.any { rem.startsWith(it) }
    }

    private fun tagPredicateStems(input: String): String {
        val sb = StringBuilder(input.length + 8)
        for (i in input.indices) {
            sb.append(input[i])
            val maxLen = minOf(3, i + 1)
            for (len in 1..maxLen) {
                val sub = input.substring(i - len + 1, i + 1)
                if (sub in P_STEMS) {
                    val next = if (i + 1 < input.length) input[i + 1] else '\u0000'
                    if (next != '\u0000' &&
                        codaOf(sub.last()) in P_CODA_SET &&
                        next.toString() in VERBAL_ENDINGS
                    ) {
                        sb.append("/P")
                    }
                    break
                }
            }
        }
        return sb.toString()
    }

    // ------------------------------------------------------------------------------------
    // Step 2: English -> Hangul (g2pkc/english.py)
    // ------------------------------------------------------------------------------------

    private fun convertEng(text: String): String {
        var s = text
        val words = LinkedHashSet<String>()
        for (m in Regex("[A-Za-z]+").findAll(text)) words.add(m.value)
        for (engWord in words.sortedByDescending { it.length }) {
            if (engWord.all { it.isUpperCase() } || !cmu.containsKey(engWord.lowercase())) {
                val hangul = buildString { for (c in engWord.uppercase()) append(KoG2PData.ENG2KOR[c] ?: c.toString()) }
                s = s.replace(engWord, hangul)
                continue
            }
            val word = engWord.lowercase()
            val arpabets = cmu.getValue(word)
            val phonemes = adjust(arpabets)
            var ret = ""
            for (i in phonemes.indices) {
                val p = phonemes[i]
                val pPrev = if (i > 0) phonemes[i - 1] else "^"
                val pNext = if (i < phonemes.size - 1) phonemes[i + 1] else "\$"
                val pNext2 = if (i < phonemes.size - 2) phonemes[i + 1] else "\$"

                ret +=
                    when {
                        p == "P" || p == "T" || p == "K" -> {
                            val prev2 = pPrev.take(2)
                            when {
                                prev2 in SHORT_VOWELS && pNext == "\$" -> toJongseong(p)
                                prev2 in SHORT_VOWELS && pNext[0] !in "AEIOULRMN" -> toJongseong(p)
                                pNext[0] in "\$BCDFGHJKLMNPQRSTVWXYZ" -> toChoseong(p) + "\u1173"
                                else -> toChoseong(p)
                            }
                        }

                        p == "B" || p == "D" || p == "G" -> {
                            toChoseong(p) + if (pNext[0] in SYLLABLE_FINAL_OR_CONSONANTS) "\u1173" else ""
                        }

                        p == "S" || p == "Z" || p == "F" || p == "V" || p == "TH" || p == "DH" ||
                            p == "SH" || p == "ZH" -> {
                            var acc = toChoseong(p)
                            acc +=
                                when {
                                    p == "SH" -> {
                                        when {
                                            pNext[0] == '$' -> "\u1175"
                                            pNext[0] in CONSONANTS -> "\u1172"
                                            else -> "Y"
                                        }
                                    }

                                    p == "ZH" -> {
                                        if (pNext[0] in SYLLABLE_FINAL_OR_CONSONANTS) "\u1175" else ""
                                    }

                                    else -> {
                                        if (pNext[0] in SYLLABLE_FINAL_OR_CONSONANTS) "\u1173" else ""
                                    }
                                }
                            acc
                        }

                        p == "TS" || p == "DZ" || p == "CH" || p == "JH" -> {
                            toChoseong(p) +
                                if (pNext[0] in SYLLABLE_FINAL_OR_CONSONANTS) {
                                    if (p == "TS" || p == "DZ") "\u1173" else "\u1175"
                                } else {
                                    ""
                                }
                        }

                        p == "M" || p == "N" || p == "NG" -> {
                            if ((p == "M" || p == "N") && pNext[0] in VOWELS) toChoseong(p) else toJongseong(p)
                        }

                        p == "L" -> {
                            when {
                                pPrev == "^" -> toChoseong("L")
                                pNext[0] in "\$BCDFGHJKLPQRSTVWXZ" -> toJongseong("L")
                                pPrev in "MN" -> toChoseong("L")
                                pNext[0] in VOWELS -> "\u11af\u1105"
                                pNext in "MN" && pNext2[0] !in VOWELS -> "\u11af\u1105\u1173"
                                else -> ""
                            }
                        }

                        p == "ER" -> {
                            (if (pPrev[0] in VOWELS) "\u110b" else "") +
                                toJungseong(p) +
                                (if (pNext[0] in VOWELS) "\u1105" else "")
                        }

                        p == "R" -> {
                            if (pNext[0] in VOWELS) toChoseong(p) else ""
                        }

                        p.isNotEmpty() && p[0] in "AEIOU" -> {
                            toJungseong(p)
                        }

                        else -> {
                            toChoseong(p)
                        }
                    }
            }
            ret = reconstruct(ret)
            ret = compose(ret)
            ret = HANGUL_RANGE.replace(ret, "")
            s = s.replace(engWord, ret)
        }
        return s
    }

    // ------------------------------------------------------------------------------------
    // Step 4: numerals (g2pkc/numerals.py)
    // ------------------------------------------------------------------------------------

    private fun convertNum(string: String): String {
        var s = string
        val tokens = LinkedHashSet<Pair<String, String>>()
        for (m in NUM_TOKEN.findAll(s)) tokens.add(m.groupValues[1] to m.groupValues[2])
        for ((num, bn) in tokens) {
            val bnS = bn.trimStart(' ')
            val spelled = processNum(num, sino = bnS !in BOUND_NOUN_SET)
            s = s.replace(num + bn, spelled + bnS)
        }

        val digits = "0123456789"
        val names = "영일이삼사오육칠팔구"
        for (i in digits.indices) s = s.replace(digits[i].toString(), "^" + names[i])
        s = s.replace("십^육", "심뉵")
        s = s.replace("백^육", "뱅뉵")
        return s
    }

    private fun processNum(
        num0: String,
        sino: Boolean,
    ): String {
        val num = num0.replace(",", "")
        if (num == "0") return "영"
        if (!sino && num == "20") return "스무"

        val digits = "123456789"
        val names = "일이삼사오육칠팔구"
        val digit2name = digits.indices.associate { digits[it] to ("^" + names[it]) }
        val modifiers = listOf("한", "두", "세", "네", "다섯", "^여섯", "일곱", "^여덟", "아홉")
        val decimals = listOf("열", "스물", "서른", "마흔", "쉰", "예순", "일흔", "여든", "아흔")
        val digit2mod = digits.indices.associate { digits[it] to modifiers[it] }
        val digit2dec = digits.indices.associate { digits[it] to decimals[it] }

        val spelledout = mutableListOf<String>()
        var name = ""
        for (k in num.indices) {
            val digit = num[k]
            val i = num.length - k - 1
            if (sino || num.length >= 3) {
                if (i == 0) {
                    name = digit2name[digit] ?: ""
                } else if (i == 1) {
                    name = (digit2name[digit] ?: "") + "십"
                    name = name.replace("일십", "십")
                }
            } else {
                if (i == 0) {
                    name = digit2mod[digit] ?: ""
                } else if (i == 1) {
                    name = digit2dec[digit] ?: ""
                }
            }

            if (digit == '0') {
                if (i % 4 == 0) {
                    val lastThree = spelledout.drop(maxOf(0, spelledout.size - 3)).joinToString("")
                    if (lastThree == "") {
                        spelledout.add("")
                        continue
                    }
                } else {
                    spelledout.add("")
                    continue
                }
            }

            when (i) {
                2 -> {
                    name = (digit2name[digit] ?: "") + "백"
                    name = name.replace("일백", "백")
                }

                3 -> {
                    name = (digit2name[digit] ?: "") + "천"
                    name = name.replace("일천", "천")
                }

                4 -> {
                    name = (digit2name[digit] ?: "") + "만"
                    name = name.replace("일만", "만")
                }

                5 -> {
                    name = (digit2name[digit] ?: "") + "십"
                    name = name.replace("일십", "십")
                }

                6 -> {
                    name = (digit2name[digit] ?: "") + "백"
                    name = name.replace("일백", "백")
                }

                7 -> {
                    name = (digit2name[digit] ?: "") + "천"
                    name = name.replace("일천", "천")
                }

                8 -> {
                    name = (digit2name[digit] ?: "") + "억"
                }

                9 -> {
                    name = (digit2name[digit] ?: "") + "십"
                }

                10 -> {
                    name = (digit2name[digit] ?: "") + "백"
                }

                11 -> {
                    name = (digit2name[digit] ?: "") + "천"
                }

                12 -> {
                    name = (digit2name[digit] ?: "") + "조"
                }

                13 -> {
                    name = (digit2name[digit] ?: "") + "십"
                }

                14 -> {
                    name = (digit2name[digit] ?: "") + "백"
                }

                15 -> {
                    name = (digit2name[digit] ?: "") + "천"
                }
            }
            spelledout.add(name)
        }
        return spelledout.joinToString("")
    }
}
