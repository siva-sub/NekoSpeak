package com.nekospeak.tts.engine.misaki

import java.text.Normalizer
import java.util.regex.Pattern

/**
 * Faithful Kotlin port of the Hebrew G2P that upstream misaki uses for `lang_code == 'h'`.
 *
 * `misaki/he.py` (pinned `fba12365`) is a 21-line wrapper around the dependency it declares as
 * `mishkal-hebrew>=0.3.2`. Two traps, both verified by execution rather than guessed:
 *  - the PyPI project literally named `mishkal` is an UNRELATED Arabic diacritizer (its
 *    `import mishkal` succeeds, but it has no `phonemize()`, so misaki.he fails at call time);
 *  - `mishkal-hebrew` was renamed to **`phonikud`** (https://github.com/thewh1teagle/phonikud),
 *    whose `phonemize(text, preserve_punctuation, preserve_stress)` is what misaki.he actually calls.
 *
 * This port matches the published **phonikud 0.4.1** with the defaults `misaki.he.HEG2P.__call__`
 * uses: expander on, stress + vocal-shva prediction on, `schema = "modern"`, `stress_placement =
 * "vowel"`. `app/src/test/resources/g2p/he_fixtures.json` is the byte-exact upstream output for the
 * parity corpus and was produced by executing upstream (see `scripts/g2p/gen_he_fixtures.py`).
 * All data tables live in the generated `HeG2pTables`.
 *
 * Upstream expects text WITH niqqud (vowel diacritics). Undiacritized Hebrew is accepted but the
 * output degrades exactly as upstream degrades (e.g. "שלום" -> "ʃˈlm"); use [hasNiqqud] to warn.
 */
class HeG2P(
    private val useExpander: Boolean = true,
    private val usePostNormalize: Boolean = true,
    private val predictStress: Boolean = true,
    private val predictVocalShva: Boolean = true,
    private val stressPlacement: String = "vowel",
    private val schema: String = "modern",
) {
    /** Upstream mutates module-global `lexicon.ADDITIONAL_PHONEMES`; keep the same state per call path. */
    private val additionalPhonemes = mutableSetOf<String>()

    /**
     * Upstream `Phonemizer.phonemize` / `misaki.he.HEG2P.__call__`.
     * Returns IPA directly (misaki's Hebrew path is not a phoneme-id mapping).
     */
    fun phonemize(
        text: String,
        preservePunctuation: Boolean = true,
        preserveStress: Boolean = true,
    ): String {
        var t = normalizeText(text)
        if (useExpander) t = expandText(t)

        // re.sub(HE_PATTERN, heb_replace_callback, text) - the callback sees the pre-substitution text.
        t = replaceRuns(t, HE_PATTERN) { original, match -> hebrewReplace(original, match) }

        // hyper phonemes: [hello](/hɛˈloʊ/) -> hɛˈloʊ
        t =
            HYPER_PATTERN.replace(t) { match ->
                val phonemes = match.groupValues[2]
                for (c in phonemes) additionalPhonemes.add(c.toString())
                phonemes
            }

        if (!preservePunctuation) {
            t = t.filter { it !in HeG2pTables.PUNCTUATION || it == ' ' }
        }
        if (!preserveStress) {
            t = t.filter { it.toString() != HeG2pTables.STRESS_PHONEME }
        }
        if (usePostNormalize) t = postClean(t)
        return t
    }

    /** Upstream `misaki.he.HEG2P.get_phonene_set` -> `mishkal.get_phoneme_set`. */
    fun getPhonemeSet(): Set<String> = HeG2pTables.SET_PHONEMES

    companion object {
        /** Niqqud (vowel points) block; undiacritized Hebrew phonemizes poorly upstream too. */
        fun hasNiqqud(text: String): Boolean = text.any { it.code in 0x05B0..0x05C7 }

        fun isHebrew(text: String): Boolean = text.any { it.code in 0x0590..0x05FF || it.code in 0xFB1D..0xFB4F }
    }

    // ---------------------------------------------------------------------------------------
    // phonemize.py
    // ---------------------------------------------------------------------------------------

    private fun hebrewReplace(
        original: String,
        match: java.util.regex.MatchResult,
    ): String {
        var word = match.group()
        val startOffset = match.start()
        if (startOffset > 0 && original[startOffset - 1] == '[') {
            // Skip if it starts with [ as it's used for hyper phonemes.
            return word
        }

        // Upstream calls `mark_vocal_shva(word)` but DISCARDS the return value, so the prediction
        // has no observable effect on this path (the Letter objects it mutates are thrown away).
        // Reproduce the call without consuming its result.
        if (predictVocalShva) markVocalShva(word)

        if (HeG2pTables.HATAMA_DIACRITIC !in word && predictStress) word = addMilraHatama(word)

        var letters = getLetters(word)
        letters = sortHatama(letters)

        var phonemes = phonemizeHebrew(letters, stressPlacement).joinToString("")

        if (usePostNormalize) phonemes = postNormalize(phonemes)

        if (schema == "modern") {
            for ((k, v) in HeG2pTables.MODERN_SCHEMA) phonemes = phonemes.replace(k, v)
        }
        return phonemes
    }

    private fun postClean(phonemes: String): String {
        val clean = StringBuilder()
        for (c in phonemes) {
            val s = c.toString()
            when {
                c == '-' -> clean.append(' ')

                HeG2pTables.SET_PHONEMES.contains(s) ||
                    additionalPhonemes.contains(s) ||
                    c == ' ' ||
                    HeG2pTables.PUNCTUATION.contains(c) -> clean.append(c)
            }
        }
        return clean.toString()
    }

    // ---------------------------------------------------------------------------------------
    // expander/ + dictionary + num2words
    // ---------------------------------------------------------------------------------------

    private fun expandText(text: String): String {
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val expanded =
            words.map { source ->
                try {
                    var word = dateToWord(source)
                    if (word == source) word = timeToWord(word)
                    if (word == source) word = numToWord(word)
                    word
                } catch (e: Exception) {
                    source
                }
            }
        return dictionaryExpand(expanded.joinToString(" "))
    }

    private fun dictionaryExpand(text: String): String = NON_WHITESPACE.replace(text) { replaceNonWhitespace(it.value) }

    private fun replaceNonWhitespace(rawSource: String): String {
        if (rawSource.isNotEmpty() && rawSource.all { it.isDigit() }) return rawSource
        HE_DICTIONARY[rawSource]?.let { return it }
        return replaceRuns(rawSource, HE_PATTERN) { _, match -> replaceHebrewOnly(match.group()) }
    }

    private fun replaceHebrewOnly(source0: String): String {
        val source = Normalizer.normalize(source0, Normalizer.Form.NFD)
        HE_DICTIONARY[source]?.let { return it }
        val withoutNikud = HE_DICTIONARY[removeNikud(source)]
        if (withoutNikud != null) return withoutNikud
        val withNikud = HE_DICTIONARY[normalizeText(source)]
        if (withNikud != null) return withNikud
        return source
    }

    // --- expander/dates.py ---
    private fun dateToWord(word: String): String {
        DATE_YMD.find(word)?.let { m ->
            tryMakeDate(m.groupValues[1].toInt(), m.groupValues[3].toInt(), m.groupValues[4].toInt())
                ?.let { return formatDate(it) }
        }
        DATE_DMY.find(word)?.let { m ->
            tryMakeDate(m.groupValues[4].toInt(), m.groupValues[3].toInt(), m.groupValues[1].toInt())
                ?.let { return formatDate(it) }
        }
        return word
    }

    private fun tryMakeDate(
        year: Int,
        month: Int,
        day: Int,
    ): java.time.LocalDate? =
        try {
            java.time.LocalDate.of(year, month, day)
        } catch (e: Exception) {
            null
        }

    private fun formatDate(date: java.time.LocalDate): String {
        val monthName = HeG2pTables.MONTHS[date.monthValue] ?: ""
        val day = numToWord(date.dayOfMonth.toString())
        val year = numToWord(date.year.toString())
        // Upstream: f"{day} בֵּ{month_name} {year}" (weekday name only when include_day_name=True).
        return "$day ${HeG2pTables.DATE_PREFIX}$monthName $year"
    }

    // --- expander/time_to_word.py ---
    private fun timeToWord(text: String): String = TIME_PATTERN.replace(text) { extractTime(it.value) }

    private fun extractTime(matched: String): String {
        val s = matched.lowercase().trim()
        HH_MM.find(s)?.let { return convertToWord(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
        AM_PM.find(s)?.let { m ->
            var h = m.groupValues[1].toInt()
            when (m.groupValues[2]) {
                "am" -> if (h == 12) h = 0
                "pm" -> if (h != 12) h += 12
            }
            return convertToWord(h, 0)
        }
        return matched
    }

    private fun convertToWord(
        hIn: Int,
        m: Int,
    ): String {
        var h = hIn
        if (h == 0) {
            h = 12
        } else if (h > 12) {
            h -= 12
        }
        val hours = HeG2pTables.TIME_HOURS[h]
        val minutes = HeG2pTables.TIME_VOCAB["minutes"]!!
        val and = HeG2pTables.TIME_VOCAB["and"]!!
        return when {
            m == 0 -> {
                hours
            }

            m in 1..9 -> {
                val minuteWord = if (m == 2) HeG2pTables.TIME_VOCAB["shtey"]!! else HeG2pTables.TIME_HOURS[m]
                "$hours $and$minuteWord $minutes"
            }

            m in 10..19 -> {
                "$hours $and${HeG2pTables.TIME_TEN_TO_TWENTY[m - 10]} $minutes"
            }

            else -> {
                val tensPart = "$and${HeG2pTables.TIME_TENS[m / 10]}"
                val unitsPart = if (m % 10 != 0) "$and${HeG2pTables.TIME_HOURS[m % 10]}" else ""
                "$hours $tensPart $unitsPart $minutes".trim()
            }
        }
    }

    // --- expander/numbers.py ---
    private fun numToWord(maybeNumber: String): String = NUMBER_PATTERN.replace(maybeNumber) { replaceNumber(it.value) }

    private fun replaceNumber(matched: String): String {
        var num = matched
        var prefix = ""
        var suffix = ""
        if (!num.startsWith("-") && num.isNotEmpty() && !num[0].isDigit()) {
            prefix = num.substring(0, 1)
            num = num.substring(1)
        }
        if (num.isNotEmpty() && !num.last().isDigit()) {
            suffix = num.substring(num.length - 1)
            num = num.substring(0, num.length - 1)
        }
        val words = num2wordsHe(num)
        val withDiacritics = addDiacritics(words)
        return "${prefix.trim()} ${withDiacritics.trim()} ${suffix.trim()}".trim()
    }

    private fun addDiacritics(words: String): String =
        words.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ") { word ->
            val direct = HeG2pTables.NUMBER_NAMES[word]
            when {
                direct != null -> {
                    direct
                }

                word.length > 1 && HeG2pTables.NUMBER_NAMES.containsKey(word.substring(1)) -> {
                    (
                        HeG2pTables.NUMBER_NAMES[word.substring(0, 1)]
                            ?: throw IllegalStateException("NUMBER_NAMES missing ${word[0]}")
                    ) +
                        HeG2pTables.NUMBER_NAMES[word.substring(1)]!!
                }

                else -> {
                    word
                }
            }
        }

    /**
     * `num2words.num2words(value, lang="he", ordinal=False)` -> `Num2Word_HE.to_cardinal`.
     * The Decimal path for integer-valued input lands on `int2word`; commas raise upstream too.
     */
    private fun num2wordsHe(value: String): String {
        if (value.contains(',')) throw NumberFormatException("comma decimal")
        var v = value
        var out = ""
        if (v.startsWith("-")) {
            v = v.substring(1)
            out = "${HeG2pTables.N2W_NEGWORD} "
        }
        val dot = v.indexOf('.')
        if (dot >= 0) {
            // to_cardinal_float: integer part, point word, then each fractional digit.
            val pre = v.substring(0, dot).ifEmpty { "0" }
            val post = v.substring(dot + 1)
            val parts = mutableListOf(int2word(pre.toLong()))
            if (post.isNotEmpty()) parts.add(HeG2pTables.N2W_POINTWORD)
            for (ch in post) parts.add(int2word((ch - '0').toLong()))
            return out + parts.joinToString(" ")
        }
        return out + int2word(v.toLong())
    }

    // --- num2words/lang_HE.py ---
    private fun int2word(
        n: Long,
        gender: Char = 'f',
        construct: Boolean = false,
        ordinal: Boolean = false,
        definite: Boolean = false,
        plural: Boolean = false,
    ): String {
        if (n == 0L) return if (ordinal) HeG2pTables.N2W_DEF + HeG2pTables.N2W_ZERO else HeG2pTables.N2W_ZERO
        val words = mutableListOf<String>()
        val chunks = splitbyx(n.toString(), 3)
        var i = chunks.size
        for (x in chunks) {
            i -= 1
            if (x == 0L) continue
            words.addAll(chunk2word(n, i, x.toInt(), gender, construct, ordinal, plural))
            if (words.size > 1) words[words.size - 1] = HeG2pTables.N2W_AND + words[words.size - 1]
        }
        return words.joinToString(" ")
    }

    private fun chunk2word(
        n: Long,
        i: Int,
        x: Int,
        gender: Char,
        construct: Boolean,
        ordinal: Boolean,
        plural: Boolean,
    ): List<String> {
        val words = mutableListOf<String>()
        val (n1, n2, n3) = getDigits(x)

        if (n3 > 0) {
            when {
                construct && n == 100L -> words.add(HeG2pTables.N2W_HUNDREDS[n3]!![1])
                n3 <= 2 -> words.add(HeG2pTables.N2W_HUNDREDS[n3]!![0])
                else -> words.add(HeG2pTables.N2W_ONES[n3]!![0] + " " + HeG2pTables.N2W_HUNDREDS[3]!![0])
            }
        }
        if (n2 > 1) words.add(HeG2pTables.N2W_TWENTIES[n2]!![0])

        if (i == 0 || x >= 11) {
            val male = if (gender == 'm' || i > 0) 1 else 0
            val cop =
                (
                    2 * (if (construct && i == 0) 1 else 0) + 4 * (if (ordinal) 1 else 0) +
                        2 * (if (plural) 1 else 0)
                ) * (if (n < 11) 1 else 0)
            if (n2 == 1) {
                when (n1) {
                    0 -> {
                        words.add(HeG2pTables.N2W_TENS[n1]!![male + cop])
                    }

                    2 -> {
                        words.add(HeG2pTables.N2W_TENS[n1]!![male])
                    }

                    else -> {
                        words.add(
                            HeG2pTables.N2W_ONES[n1]!![male] + " " + HeG2pTables.N2W_TENS[1]!![male],
                        )
                    }
                }
            } else if (n1 > 0) {
                words.add(HeG2pTables.N2W_ONES[n1]!![male + cop])
            }
        }

        val constructLast = construct && (n % pow1000(i) == 0L)
        val cIdx = if (constructLast) 1 else 0

        if (i == 1) {
            when {
                x >= 11 -> {
                    words[words.size - 1] = words.last() + " " + HeG2pTables.N2W_THOUSANDS[1]!![0]
                }

                n1 == 0 -> {
                    words.add(HeG2pTables.N2W_TENS[0]!![3] + " " + HeG2pTables.N2W_THOUSANDS[3]!![cIdx])
                }

                n1 <= 2 -> {
                    words.add(HeG2pTables.N2W_THOUSANDS[n1]!![0])
                }

                else -> {
                    words.add(
                        HeG2pTables.N2W_ONES[n1]!![3] + " " + HeG2pTables.N2W_THOUSANDS[3]!![cIdx],
                    )
                }
            }
        } else if (i > 1) {
            when {
                x >= 11 -> {
                    words[words.size - 1] =
                        words.last() + " " + HeG2pTables.N2W_LARGE[i - 1]!![cIdx]
                }

                n1 == 0 -> {
                    words.add(
                        HeG2pTables.N2W_TENS[0]!![1 + 2 * cIdx] + " " + HeG2pTables.N2W_LARGE[i - 1]!![cIdx],
                    )
                }

                n1 == 1 -> {
                    words.add(HeG2pTables.N2W_LARGE[i - 1]!![0])
                }

                else -> {
                    words.add(
                        HeG2pTables.N2W_ONES[n1]!![1 + 2 * (if (constructLast || x == 2) 1 else 0)] +
                            " " + HeG2pTables.N2W_LARGE[i - 1]!![cIdx],
                    )
                }
            }
        }
        return words
    }

    /** `num2words.utils.get_digits`: [units, tens, hundreds] of a <1000 chunk. */
    private fun getDigits(x: Int): Triple<Int, Int, Int> {
        val s = x.toString().padStart(3, '0')
        return Triple(s[2] - '0', s[1] - '0', s[0] - '0')
    }

    /** `num2words.utils.splitbyx(n, 3)`: base-1000 chunks from most significant first. */
    private fun splitbyx(
        n: String,
        x: Int,
    ): List<Long> {
        val result = mutableListOf<Long>()
        val length = n.length
        if (length <= x) {
            result.add(n.toLong())
            return result
        }
        val start = length % x
        if (start > 0) result.add(n.substring(0, start).toLong())
        var i = start
        while (i < length) {
            result.add(n.substring(i, minOf(i + x, length)).toLong())
            i += x
        }
        return result
    }

    private fun pow1000(i: Int): Long {
        var r = 1L
        repeat(i) { r *= 1000L }
        return r
    }
}

// ---------------------------------------------------------------------------------------------
// Pure helpers (upstream variants.py / utils.py / syllables.py / hebrew.py)
// ---------------------------------------------------------------------------------------------

private const val SHVA = "\u05B0"
private const val SIN = "\u05C2"
private const val PATAH = "\u05B7"
private const val KAMATZ = "\u05B8"
private const val HATAF_KAMATZ = "\u05B3"
private const val DAGESH = "\u05BC"
private const val HOLAM = "\u05B9"
private const val HIRIK = "\u05B4"
private const val KUBUTS = "\u05BB"
private const val TSERE = "\u05B5"
private const val SEGOL = "\u05B6"
private const val VAV = "\u05D5"
private const val ALEF = "\u05D0"
private const val YOD = "\u05D9"
private const val SHIN = "\u05E9"
private const val HET = "\u05D7"
private const val HE = "\u05D4"
private const val AYIN = "\u05E2"
private const val TAV = "\u05EA"
private const val ALEF_TSERE = "\u05D0\u05B5"

private const val VOWELS = "aeiou"

/** `syllables.VOWEL_DIACS` = chr(0x05B1..0x05BB) + chr(0x05C7) + chr(0x05BD). */
private const val VOWEL_DIACS = "\u05B1\u05B2\u05B3\u05B4\u05B5\u05B6\u05B7\u05B8\u05B9\u05BA\u05BB\u05C7\u05BD"
private const val VAV_QUBUTS = "\u05D5\u05BC"

/** `variants.Letter.diac` drops `lexicon.SET_ENHANCED_DIACRITICS`. */
private val SET_ENHANCED_DIACRITICS =
    linkedSetOf(
        HeG2pTables.HATAMA_DIACRITIC,
        HeG2pTables.PREFIX_DIACRITIC,
        HeG2pTables.VOCAL_SHVA_DIACRITIC,
    )

private val SORT_DIACRITICS_PATTERN = Pattern.compile("(\\p{L})(\\p{M}+)")
private val LETTERS_PATTERN = Pattern.compile("(\\p{L})([\\p{M}'|]*)")
private val PATAH_LIKE = Regex("[\u05B7-\u05B8]")

/**
 * `lexicon.HE_PATTERN` = `[\u05b0-\u05ea` + NON_STANDARD_DIAC + `"]+`.
 * NON_STANDARD_DIAC contributes U+05AB (ole), U+05AF (masora) and the literal `|`, `'`, `"`.
 * NOTE: U+05AF is BELOW U+05B0, so it is NOT covered by the \u05b0-\u05ea range and must be listed.
 */
private val HE_PATTERN = Pattern.compile("[\u05B0-\u05EA\u05AB\u05AF|'\"]+")

/** `lexicon.HE_NIKUD_PATTERN` = `[\u05b0-\u05c7` + NON_STANDARD_DIAC + `]` (again U+05AF is out of range). */
private val HE_NIKUD_PATTERN = Pattern.compile("[\u05B0-\u05C7\u05AB\u05AF|']")

private val NON_WHITESPACE = Regex("\\S+")
private val HYPER_PATTERN = Regex("\\[(.+?)\\]\\(\\/(.+?)\\/\\)")

private val DATE_YMD = Regex("^(\\d{4})([-./])(\\d{1,2})\\2(\\d{1,2})$")
private val DATE_DMY = Regex("^(\\d{1,2})([-./])(\\d{1,2})\\2(\\d{4})$")
private val TIME_PATTERN = Regex("(\\d{1,2})([apm]{2})|(\\d{1,2}):(\\d{2})")
private val HH_MM = Regex("^(\\d{1,2}):(\\d{2})")
private val AM_PM = Regex("^(\\d{1,2})([apm]{2})")
private val NUMBER_PATTERN = Regex("[^\\d\\-]?-?\\d+(?:[.,]\\d+)?[^\\d]?")

private val POST_GLOTTAL = Regex("\u0294$")
private val POST_H = Regex("h$")
private val POST_STRESS_H = Regex("\u02C8h$")
private val POST_IJ = Regex("ij$")

/** `Dictionary.load_dictionaries`: JSON values keyed by `normalize(key)`. */
private val HE_DICTIONARY: Map<String, String> by lazy {
    val map = LinkedHashMap<String, String>()
    for (source in listOf(HeG2pTables.SYMBOLS, HeG2pTables.SPECIAL, HeG2pTables.RASHEJ_TEVOT)) {
        for ((k, v) in source) {
            val nk = normalizeText(k)
            if (nk.isNotEmpty() && v.isNotEmpty()) map[nk] = v
        }
    }
    map
}

/** `variants.Letter`. `all_diac` is mutated by `mark_vocal_shva` / `sort_hatama`. */
private class Letter(
    charRaw: String,
    diacRaw: String,
) {
    val char: String = normalizeText(charRaw)
    var allDiac: String = normalizeText(diacRaw)
    val diac: String = allDiac.filter { it.toString() !in SET_ENHANCED_DIACRITICS }

    override fun toString(): String = char + allDiac
}

private data class VavResult(
    val phonemes: List<String>,
    val skipConsonants: Boolean,
    val skipDiacritics: Boolean,
    val skipOffset: Int,
)

/** `utils.normalize`. */
private fun normalizeText(text: String): String {
    var t = Normalizer.normalize(text, Normalizer.Form.NFD)
    t =
        replaceRuns(t, SORT_DIACRITICS_PATTERN) { _, m ->
            m.group(1) +
                m
                    .group(2)
                    .toCharArray()
                    .sorted()
                    .joinToString("")
        }
    t = t.replace("\u05F4", "\"")
    t = t.replace("\u05F3", "'")
    // lexicon.DEDUPLICATE
    t = t.replace("\u05F3", "'")
    t = t.replace("\u05BE", "-")
    return t
}

/** `utils.remove_nikud`. */
private fun removeNikud(text: String): String = HE_NIKUD_PATTERN.matcher(text).replaceAll("")

/** `utils.get_letters`. */
private fun getLetters(word: String): MutableList<Letter> {
    val m = LETTERS_PATTERN.matcher(word)
    val letters = mutableListOf<Letter>()
    while (m.find()) letters.add(Letter(m.group(1), m.group(2)))
    return letters
}

/** `utils.sort_hatama`. */
private fun sortHatama(letters: MutableList<Letter>): MutableList<Letter> {
    for (i in 0 until letters.size - 1) {
        val diacs = letters[i].allDiac.toMutableList()
        if (diacs.contains(HeG2pTables.HATAMA_DIACRITIC[0]) &&
            diacs.contains(HeG2pTables.NIKUD_HASER_DIACRITIC[0])
        ) {
            diacs.remove(HeG2pTables.HATAMA_DIACRITIC[0])
            letters[i].allDiac = diacs.joinToString("")
            letters[i + 1].allDiac += HeG2pTables.HATAMA_DIACRITIC
        }
    }
    return letters
}

/** `syllables.has_vowel_diacs`. */
private fun hasVowelDiacs(s: String): Boolean {
    if (s == VAV_QUBUTS) return true
    return VOWEL_DIACS.any { s.contains(it) }
}

/** `syllables.get_syllables`. */
private fun getSyllables(word: String): MutableList<String> {
    val letters = getLetters(word)
    val syllables = mutableListOf<String>()
    var cur = ""
    var vowelState = false

    var i = 0
    while (i < letters.size) {
        val letter = letters[i]
        val hasVowel = hasVowelDiacs(letter.toString()) || (i == 0 && letter.allDiac.contains(SHVA))
        val vav1 = i + 2 < letters.size && letters[i + 2].char == VAV
        val vav2 = i + 3 < letters.size && letters[i + 3].char == VAV

        if (hasVowel) {
            if (vowelState) {
                syllables.add(cur)
                cur = letter.toString()
            } else {
                cur += letter.toString()
            }
            vowelState = true
        } else {
            cur += letter.toString()
        }

        i += 1

        if (vav1 && vav2) {
            if (cur.isNotEmpty()) {
                syllables.add(cur + letters[i].toString())
                cur = ""
            }
            cur = letters[i + 1].toString() + letters[i + 2].toString()
            i += 3
            vowelState = true
        } else if (vav1 && letters[i + 1].diac.isNotEmpty()) {
            if (cur.isNotEmpty()) {
                syllables.add(cur)
                cur = ""
            }
            vowelState = false
        }
    }
    if (cur.isNotEmpty()) syllables.add(cur)
    return syllables
}

/** `utils.add_milra_hatama`. */
private fun addMilraHatama(word: String): String {
    val syllables = getSyllables(word)
    if (syllables.isEmpty()) return word
    var stressIndex = -1
    if (syllables.size == 1) stressIndex = 0
    // Python list[-1] == last element.
    val index = if (stressIndex < 0) syllables.size + stressIndex else stressIndex

    val milra = syllables[index]
    val letters = getLetters(milra)
    letters[0].allDiac += HeG2pTables.HATAMA_DIACRITIC
    syllables[index] = letters.joinToString("")
    return syllables.joinToString("")
}

/** `utils.mark_vocal_shva`. */
private fun markVocalShva(word: String): String {
    val letters = getLetters(word)
    if (letters.isEmpty()) return word
    val first = letters[0]
    when {
        HeG2pTables.VOCAL_SHVA_FIRST.contains(first.char) -> {
            first.allDiac += HeG2pTables.VOCAL_SHVA_DIACRITIC
        }

        letters.size > 1 && HeG2pTables.VOCAL_SHVA_SECOND.contains(letters[1].char) -> {
            first.allDiac += HeG2pTables.VOCAL_SHVA_DIACRITIC
        }

        HeG2pTables.VOCAL_SHVA_PREFIX.contains(first.char) &&
            first.allDiac.contains(HeG2pTables.PREFIX_DIACRITIC) -> {
            first.allDiac += HeG2pTables.VOCAL_SHVA_DIACRITIC
        }
    }
    for (letter in letters) {
        if (letter.allDiac.contains(HeG2pTables.PREFIX_DIACRITIC)) {
            letter.allDiac = letter.allDiac.replace("|", "") + "|"
        }
    }
    return letters.joinToString("")
}

/** `utils.sort_stress` (default `placement = "vowel"`). */
private fun sortStress(
    phonemes: List<String>,
    placement: String,
): List<String> {
    val joined = phonemes.joinToString("")
    if (!joined.contains(HeG2pTables.STRESS_PHONEME)) return phonemes
    if (!VOWELS.any { joined.contains(it) }) return phonemes

    val cleaned = phonemes.filter { it != HeG2pTables.STRESS_PHONEME }
    if (placement == "syllable") return listOf(HeG2pTables.STRESS_PHONEME) + cleaned

    for (i in cleaned.indices) {
        val phoneme = cleaned[i]
        val j = phoneme.indexOfFirst { it in VOWELS }
        if (j >= 0) {
            val result = cleaned.toMutableList()
            result[i] = phoneme.substring(0, j) + HeG2pTables.STRESS_PHONEME + phoneme.substring(j)
            return result
        }
    }
    return cleaned
}

/** `hebrew.handle_yud`. */
private fun handleYud(
    cur: Letter,
    prev: Letter?,
    next: Letter?,
): Boolean =
    next != null &&
        cur.diac.isEmpty() &&
        prev != null &&
        prev.char + prev.diac != ALEF_TSERE &&
        !(next.char == VAV && next.diac.isNotEmpty() && !next.diac.contains(SHVA))

/** `hebrew.handle_vav`. */
private fun handleVav(
    cur: Letter,
    prev: Letter?,
    next: Letter?,
): VavResult {
    if (prev != null && prev.diac.contains(SHVA) && cur.diac.contains(HOLAM)) {
        return VavResult(listOf("vo"), true, true, 0)
    }
    if (next != null && next.char == VAV) {
        val diac = cur.diac + next.diac
        if (diac.contains(HOLAM)) return VavResult(listOf("vo"), true, true, 1)
        if (cur.diac == next.diac) return VavResult(listOf("vu"), true, true, 1)
        if (cur.diac.contains(HIRIK)) return VavResult(listOf("vi"), true, true, 0)
        if (cur.diac.contains(SHVA) && next.diac.isEmpty()) return VavResult(listOf("v"), true, true, 0)
        if (cur.diac.contains(KAMATZ) || cur.diac.contains(PATAH)) return VavResult(listOf("va"), true, true, 0)
        if (cur.diac.contains(TSERE) || cur.diac.contains(SEGOL)) return VavResult(listOf("ve"), true, true, 0)
        return VavResult(emptyList(), false, false, 0)
    }
    if (PATAH_LIKE.containsMatchIn(cur.diac)) return VavResult(listOf("va"), true, true, 0)
    if (cur.diac.contains(TSERE) || cur.diac.contains(SEGOL)) return VavResult(listOf("ve"), true, true, 0)
    if (cur.diac.contains(HOLAM)) return VavResult(listOf("o"), true, true, 0)
    if (cur.diac.contains(KUBUTS) || cur.diac.contains(DAGESH)) return VavResult(listOf("u"), true, true, 0)
    if (cur.diac.contains(SHVA) && prev == null) return VavResult(listOf("ve"), true, true, 0)
    if (cur.diac.contains(HIRIK)) return VavResult(listOf("vi"), true, true, 0)
    if (next != null && cur.diac.isEmpty()) return VavResult(emptyList(), true, true, 0)
    return VavResult(listOf("v"), true, true, 0)
}

/** `hebrew.phonemize_hebrew`. */
private fun phonemizeHebrew(
    letters: List<Letter>,
    placement: String,
): List<String> {
    val phonemes = mutableListOf<String>()
    var i = 0
    while (i < letters.size) {
        val prev = if (i > 0) letters[i - 1] else null
        val next = if (i + 1 < letters.size) letters[i + 1] else null
        val (p, skip) = letterToPhonemes(letters[i], prev, next, placement)
        phonemes.addAll(p)
        i += skip + 1
    }
    return phonemes
}

/** `hebrew.letter_to_phonemes`. */
private fun letterToPhonemes(
    cur: Letter,
    prev: Letter?,
    next: Letter?,
    placement: String,
): Pair<List<String>, Int> {
    val curPhonemes = mutableListOf<String>()
    var skipDiacritics = false
    var skipConsonants = false
    var skipOffset = 0

    if (cur.allDiac.contains(HeG2pTables.NIKUD_HASER_DIACRITIC)) {
        skipConsonants = true
        skipDiacritics = true
    } else if (cur.char == ALEF && cur.diac.isEmpty() && prev != null) {
        if (next != null && next.char != VAV) skipConsonants = true
    } else if (cur.char == YOD && handleYud(cur, prev, next)) {
        skipConsonants = true
    } else if (cur.char == SHIN && cur.diac.contains(SIN)) {
        if (next != null && next.char == SHIN && next.diac.isEmpty() && PATAH_LIKE.containsMatchIn(cur.diac)) {
            // ^ יששכר
            curPhonemes.add("sa")
            skipConsonants = true
            skipDiacritics = true
            skipOffset += 1
        } else {
            curPhonemes.add("s")
            skipConsonants = true
        }
    } else if (cur.char == SHIN && cur.diac.isEmpty() && prev != null && prev.diac.contains(SIN)) {
        // shin without nikud after sin = sin
        curPhonemes.add("s")
        skipConsonants = true
    } else if (next == null && cur.char == HET && cur.diac.contains(PATAH)) {
        curPhonemes.add("ax")
        skipDiacritics = true
        skipConsonants = true
    } else if (next == null && cur.char == HE && cur.diac.contains(PATAH)) {
        curPhonemes.add("ah")
        skipDiacritics = true
        skipConsonants = true
    } else if (next == null && cur.char == AYIN && cur.diac.contains(PATAH)) {
        curPhonemes.add("a")
        skipDiacritics = true
        skipConsonants = true
    }

    if (cur.diac.contains("'") && HeG2pTables.GERESH_PHONEMES.containsKey(cur.char)) {
        curPhonemes.add(HeG2pTables.GERESH_PHONEMES[cur.char] ?: "")
        if (cur.char == TAV) {
            skipDiacritics = true
            skipConsonants = true
        } else {
            skipConsonants = true
        }
    } else if (cur.diac.contains(DAGESH) &&
        HeG2pTables.LETTERS_PHONEMES.containsKey(cur.char + DAGESH)
    ) {
        curPhonemes.add(HeG2pTables.LETTERS_PHONEMES[cur.char + DAGESH] ?: "")
        skipConsonants = true
    } else if (cur.char == VAV && !cur.allDiac.contains(HeG2pTables.NIKUD_HASER_DIACRITIC)) {
        val vav = handleVav(cur, prev, next)
        curPhonemes.addAll(vav.phonemes)
        skipConsonants = vav.skipConsonants
        skipDiacritics = vav.skipDiacritics
        skipOffset += vav.skipOffset
    }

    if (!skipConsonants) curPhonemes.add(HeG2pTables.LETTERS_PHONEMES[cur.char] ?: "")

    if (cur.diac.contains(KAMATZ) && next != null && next.diac.contains(HATAF_KAMATZ)) {
        curPhonemes.add("o")
        skipDiacritics = true
    }

    val nikud: List<String> =
        when {
            !skipDiacritics -> cur.allDiac.map { HeG2pTables.NIKUD_PHONEMES[it.toString()] ?: "" }
            cur.allDiac.contains(HeG2pTables.HATAMA_DIACRITIC) -> listOf(HeG2pTables.STRESS_PHONEME)
            else -> emptyList()
        }
    curPhonemes.addAll(nikud)

    var out = sortStress(curPhonemes, placement)
    out = out.filter { p -> p.all { i -> HeG2pTables.SET_PHONEMES.contains(i.toString()) } }
    out = out.filter { it.isNotEmpty() }
    return out to skipOffset
}

/** `utils.post_normalize`. */
private fun postNormalize(phonemes: String): String =
    phonemes.split(" ").joinToString(" ") { word ->
        var w = POST_GLOTTAL.replace(word, "")
        w = POST_H.replace(w, "")
        w = POST_STRESS_H.replace(w, "")
        w = POST_IJ.replace(w, "i")
        w
    }

/**
 * Python `re.sub(pattern, replacer, text)` semantics: scan the ORIGINAL text, hand the callback
 * the original text plus the match, and splice literal replacements (so `$`/`\` in phonemes are safe).
 */
private fun replaceRuns(
    text: String,
    pattern: Pattern,
    replacer: (String, java.util.regex.MatchResult) -> String,
): String {
    val matcher = pattern.matcher(text)
    val sb = StringBuilder()
    var last = 0
    while (matcher.find()) {
        sb.append(text, last, matcher.start())
        sb.append(replacer(text, matcher.toMatchResult()))
        last = matcher.end()
    }
    sb.append(text, last, text.length)
    return sb.toString()
}
