package com.nekospeak.tts.engine.misaki

import java.util.ArrayDeque
import java.util.Locale

/**
 * Faithful port of upstream `misaki/vi.py` (`VIG2P`).
 *
 * The pipeline of `VIG2P.__call__` is:
 *
 * 1. `text.replace('_',' ').replace('-',' ')` (when `substr_tokenize`),
 * 2. pull custom phoneme links `[word](/ipa/)` out via `LINK_REGEX`,
 * 3. `ViCleaner.clean_text`,
 * 4. the underthesea regex tokenizer, then split `.`/`,` into their own tokens,
 * 5. per token: punctuation / custom phoneme / [convert] + [substr2ipa].
 *
 * `substr2ipa` decomposes non-Vietnamese tokens back-to-front into the longest
 * convertable suffix, falling back to Vietnamese letter names and (for pure-ASCII
 * lowercase words) the injected English G2P.
 *
 * The syllable tables come from [ViData] and were dumped from the executed upstream
 * module, so no character is hand-copied.
 *
 * @param enG2P returns English phonemes for one lowercase token, or `null` when the
 *   token is unknown. Upstream constructs `VIG2P(enable_en_g2p=False)` for parity
 *   fixtures, which is modelled by leaving this `null`.
 */
class ViG2P(
    private val data: ViData,
    private val enG2P: ((String) -> String?)? = null,
    private val dialect: String = "north",
    private val glottal: Int = 0,
    private val toneType: Int = 0,
    private val palatals: Int = 0,
    private val substrTokenize: Boolean = true,
    private val cleanAbbr: Boolean = true,
    private val cleanAcronym: Boolean = true,
    private val unk: String = "❓",
) {
    private val tables = data.tables
    private val cleaner = ViCleaner(data, cleanAbbr, cleanAcronym)

    private val dialectCode: Char =
        when (dialect) {
            "north", "central", "south" -> dialect[0]
            else -> throw NotImplementedError("Vietnamese dialect $dialect")
        }

    private val pham: Int = if (toneType == 0) 1 else 0
    private val cao: Int = if (toneType == 0) 0 else 1

    private val linkRegex = data.regexes.getValue("link")
    private val enViRegex = data.regexes.getValue("en_vi")
    private val viOnlyRegex = data.regexes.getValue("vi_only")

    private val punctuationOpenClose = setOf(")", "}", "]")
    private val punctuationClose = setOf(".", ",", ";", ":", "!", "?", ")", "}", "]")
    private val punctuationOpen = setOf("(", "{", "[")
    private val quotes = setOf("\"", "'", "–", "“", "”")
    private val quoteOutput = setOf("“", "”")
    private val whitespace = unicodeRegex("(?U)\\s+")

    // ------------------------------------------------------------------ #
    // public API
    // ------------------------------------------------------------------ #

    fun phonemize(text: String): String {
        var current = text
        if (substrTokenize) current = current.replace("_", " ").replace("-", " ")

        val customDict = HashMap<String, String>()
        val linked = current
        for (m in linkRegex.findAll(linked)) {
            val word = m.groupValues[1]
            val customPhoneme = m.groupValues[2]
            customDict[word.lowercase(Locale.ROOT).trim()] = customPhoneme.replace("/", "")
            current = current.replace(m.value, word)
        }

        val normalized = cleaner.cleanText(current)
        val rawTokens = ViRegexTokenizer.tokenize(normalized, data)

        val tokens = mutableListOf<String>()
        for (word in rawTokens) {
            val replaced = word.replace(".", " . ").replace(",", " , ")
            tokens.addAll(replaced.split(whitespace).filter { it.isNotEmpty() })
        }

        val ipa = mutableListOf<String>()
        for (raw in tokens) {
            if (!enViRegex.matches(raw)) {
                ipa.add("[$raw]")
                continue
            }
            var token = raw
            if (token in punctuationClose) {
                if (token in punctuationOpenClose) token = ")"
                ipa.add(token)
                continue
            }
            if (token in punctuationOpen) {
                ipa.add("(")
                continue
            }
            if (token in quotes) {
                if (token in quoteOutput) token = "\""
                ipa.add(token)
                continue
            }
            val custom = customDict[token.lowercase(Locale.ROOT).trim()]
            if (custom != null) {
                ipa.add(custom)
                continue
            }
            val firstTry = convert(token.lowercase(Locale.ROOT), "/")
            for (sub in substr2ipa(token, firstTry)) {
                var subIpa = sub.ipa
                if ('/' in subIpa) {
                    val pieces = subIpa.split("/")
                    subIpa = pieces[0] + pieces[1] + pieces[2] + pieces[3]
                }
                ipa.add(subIpa)
            }
        }
        return ipa.joinToString(" ")
    }

    // ------------------------------------------------------------------ #
    // convert / trans
    // ------------------------------------------------------------------ #

    private data class Syllable(
        val ons: String,
        val nuc: String,
        val cod: String,
        val ton: String,
    )

    /** `convert(word, dialect, glottal, pham, cao, palatals, delimit)`. */
    fun convert(
        word: String,
        delimit: String = "/",
    ): String {
        val syllable = trans(word) ?: return "[$word]"
        return listOf(syllable.ons, syllable.nuc, syllable.cod, syllable.ton)
            .joinToString(delimit) { it }
    }

    private fun trans(word: String): Syllable? {
        val onsets = tables.onsets
        val nuclei = tables.nuclei
        val codas = tables.codas
        val onglides = tables.onglides
        val offglides = tables.offglides
        val onoffglides = tables.onoffglides
        val qu = tables.qu
        val gi = tables.gi

        var ons = ""
        var nuc = ""
        var cod = ""
        var ton = ""
        var oOffset = 0
        var cOffset = 0
        val l = word.length
        if (l == 0) return null

        if (l >= 3 && word.substring(0, 3) in onsets) {
            ons = onsets.getValue(word.substring(0, 3))
            oOffset = 3
        } else if (l >= 2 && word.substring(0, 2) in onsets) {
            ons = onsets.getValue(word.substring(0, 2))
            oOffset = 2
        } else if (word[0].toString() in onsets) {
            ons = onsets.getValue(word[0].toString())
            oOffset = 1
        }

        if (l >= 2 && word.substring(l - 2) in codas) {
            cod = codas.getValue(word.substring(l - 2))
            cOffset = 2
        } else if (word[l - 1].toString() in codas) {
            cod = codas.getValue(word[l - 1].toString())
            cOffset = 1
        }

        val nucl: String
        if (l >= 2 && word.substring(0, 2) in gi && cod.isNotEmpty() && l == 3) {
            nucl = "i"
            ons = "z"
        } else {
            nucl = if (oOffset + cOffset <= l) word.substring(oOffset, l - cOffset) else ""
        }

        when {
            nucl in nuclei -> {
                if (oOffset == 0 && glottal == 1 && word[0].toString() !in onsets) {
                    ons = "ʔ" + nuclei.getValue(nucl)
                } else {
                    nuc = nuclei.getValue(nucl)
                }
            }

            nucl in onglides && ons != "kw" -> {
                nuc = onglides.getValue(nucl)
                ons = if (ons.isNotEmpty()) ons + "w" else "w"
            }

            nucl in onglides && ons == "kw" -> {
                nuc = onglides.getValue(nucl)
            }

            nucl in onoffglides -> {
                val value = onoffglides.getValue(nucl)
                cod = value.last().toString()
                nuc = value.dropLast(1)
                if (ons != "kw") ons = if (ons.isNotEmpty()) ons + "w" else "w"
            }

            nucl in offglides -> {
                val value = offglides.getValue(nucl)
                cod = value.last().toString()
                nuc = value.dropLast(1)
            }

            word in gi -> {
                ons = gi.getValue(word)[0].toString()
                nuc = gi.getValue(word)[1].toString()
            }

            word in qu -> {
                ons = qu.getValue(word).dropLast(1)
                nuc = qu.getValue(word).last().toString()
            }

            else -> {
                return null
            }
        }

        // Velar fronting (Northern dialect)
        if (dialectCode == 'n') {
            if (nuc == "a") {
                if (cod == "k" && cOffset == 2) nuc = "ɛ"
                if (cod == "ɲ" && nuc == "a") nuc = "ɛ"
            }
            if (nuc !in listOf("i", "e", "ɛ")) {
                if (cod == "ɲ") cod = "ɲ"
            } else if (palatals != 1 && nuc in listOf("i", "e", "ɛ")) {
                if (cod == "ɲ") cod = "ɲ"
            }
            if (palatals == 1 && cod == "k" && nuc in listOf("i", "e", "ɛ")) {
                cod = "c"
            }
        } else {
            // Velar fronting (Southern and Central dialects)
            if (nuc in listOf("i", "e")) {
                if (cod == "k") cod = "t"
                if (cod == "ŋ") cod = "n"
            } else if (nuc in listOf("iə", "ɯə", "uə", "u", "ɯ", "ɤ", "o", "ɔ", "ă", "ɤ̆")) {
                if (cod == "t") cod = "k"
                if (cod == "n") cod = "ŋ"
            }
        }

        // Monophthongization (Southern dialects)
        if (dialectCode == 's' && cod in listOf("m", "p")) {
            if (nuc == "iə") nuc = "i"
            if (nuc == "uə") nuc = "u"
            if (nuc == "ɯə") nuc = "ɯ"
        }

        val tonelist = word.mapNotNull { tables.tonesP[it.toString()] }
        ton =
            if (tonelist.isNotEmpty()) {
                tonelist.last()
            } else if (pham == 0 && cao == 0) {
                if (dialectCode == 'c') "35" else "33"
            } else {
                "1"
            }

        if (cOffset != 0) {
            if ((dialectCode == 'n' || dialectCode == 's') &&
                ton == "21g" &&
                cod in listOf("p", "t", "k")
            ) {
                ton = "21"
            }
            if (((dialectCode == 'n' && ton == "24") || (dialectCode == 'c' && ton == "13")) &&
                cod in listOf("p", "t", "k")
            ) {
                ton = "45"
            }
            if (cao == 1) {
                if (ton == "5" && cod in listOf("p", "t", "k")) ton = "5b"
                if (ton == "6" && cod in listOf("p", "t", "k")) ton = "6b"
            }
            if (nuc in listOf("u", "o", "ɔ")) {
                if (cod == "ŋ") cod = "ŋ͡m"
                if (cod == "k") cod = "k͡p"
            }
        }

        return Syllable(ons, nuc, cod, ton)
    }

    // ------------------------------------------------------------------ #
    // substr2ipa
    // ------------------------------------------------------------------ #

    private data class SubToken(
        val parent: String?,
        val text: String,
        val ipa: String,
    )

    private fun substr2ipa(
        original: String,
        ipa: String,
    ): List<SubToken> {
        if ('[' !in ipa) return listOf(SubToken(null, original, ipa))

        if (original.lowercase(Locale.ROOT).uppercase(Locale.ROOT) == original) {
            val mapping = if (viOnlyRegex.containsMatchIn(original)) tables.viLetters else tables.enLetters
            return original.lowercase(Locale.ROOT).map { ch ->
                val key = ch.toString()
                SubToken(original, key, convert(mapping[key] ?: key, "/"))
            }
        }

        val origTk = original
        var tk = original.lowercase(Locale.ROOT)
        if (!viOnlyRegex.containsMatchIn(tk)) {
            val english = enG2P?.invoke(tk)
            if (english != null && unk !in english) return listOf(SubToken(null, tk, english))
        }

        if (!substrTokenize) return listOf(SubToken(null, tk, ipa))

        val parents = ArrayDeque<String?>()
        val parts = ArrayDeque<String>()
        val subIpas = ArrayDeque<String>()
        while (tk.isNotEmpty()) {
            if (tk.length == 1) {
                val char = tk
                val subIpa = convert(tables.viLetters[char] ?: char, "/")
                parents.addFirst(origTk)
                parts.addFirst(char)
                subIpas.addFirst(subIpa)
                break
            }

            var start = -1
            var convertedIpa = ""
            for (i in tk.length - 1 downTo 0) {
                val suffix = tk.substring(i)
                val subTk = if (suffix.length > 1) suffix else (tables.viLetters[suffix] ?: suffix)
                val candidate = convert(subTk, "/")
                if ('[' !in candidate) {
                    start = i
                    convertedIpa = candidate
                }
            }

            if (start != -1) {
                parents.addFirst(origTk)
                subIpas.addFirst(convertedIpa)
                parts.addFirst(tk.substring(start))
                tk = tk.substring(0, start)
            } else {
                break
            }
        }

        val parentsList = parents.toList()
        val partsList = parts.toList()
        val ipasList = subIpas.toList()
        return parentsList.indices.map { SubToken(parentsList[it], partsList[it], ipasList[it]) }
    }
}
