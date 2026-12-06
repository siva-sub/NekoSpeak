package com.nekospeak.tts.engine.misaki

import java.util.regex.Pattern

/**
 * Byte-exact port of spaCy's English tokenizer (`spacy/tokenizer.pyx`) driven by the tables
 * in [SpacyTokenizerData], which are generated from executed spaCy 3.8.16 / en_core_web_sm
 * 3.8.0 by `scripts/g2p/gen_en_tokenizer.py`.
 *
 * Upstream `misaki/en.py` builds its tokens as
 *
 *     self.nlp = spacy.load('en_core_web_sm', enable=['tok2vec', 'tagger'])
 *     [MToken(text=tk.text, tag=tk.tag_, whitespace=tk.whitespace_) for tk in doc]
 *
 * so `token.text` / `token.whitespace_` — i.e. exactly this tokenizer — decide what the
 * POS tagger sees and how the Lexicon/retokenize pipeline splits words. The previous
 * whitespace + leading/trailing-punctuation heuristic could not produce spaCy's infix
 * splits (`don't` -> `do` + `n't`, `well-known` -> `well` + `-` + `known`), its
 * exception tokens (`gonna` -> `gon` + `na`, `cannot` -> `can` + `not`), or its single-token
 * URLs/e-mails.
 *
 * The port follows `Tokenizer._tokenize_affixes` -> `_split_affixes` -> `_attach_tokens`,
 * then `_apply_special_cases` (the `PhraseMatcher` re-join), including its quirks:
 *  * whitespace runs are real tokens: a run of `n >= 2` whitespace chars becomes one token
 *    holding all but the first char (the first is `token.whitespace_` of the token before),
 *  * `token.whitespace_` is `" "` or `""` only (spaCy's `spacy` flag),
 *  * the last token of the text gets `whitespace_ = " "` only if the text ends in exactly
 *    one space that belonged to a non-whitespace run,
 *  * an exception token also carries its own NORM override (`token.norm_`); the POS tagger
 *    hashes NORM, so it has to travel with the token.
 */
class SpacyTokenizer {
    /** `token.text` + `token.whitespace_` (which is `" "` or `""`), plus `token.norm_` when an
     * exception overrides it (e.g. the `na` of `gonna` is NORM `to`). */
    data class Token(
        val text: String,
        val whitespace: String,
        val norm: String? = null,
    )

    private val prefix: Pattern = Pattern.compile(SpacyTokenizerData.PREFIX_PATTERN)
    private val suffix: Pattern = Pattern.compile(SpacyTokenizerData.SUFFIX_PATTERN)
    private val infix: Pattern = Pattern.compile(SpacyTokenizerData.INFIX_PATTERN)

    // Android ICU rejects BOTH (?U) and the Java flag; Unicode classes are its
    // default. Host Java needs the flag. Probe the backend rather than weaken the
    // Unicode pattern or couple this pure tokenizer to Android runtime classes.
    private val url: Pattern =
        SpacyTokenizerData.URL_PATTERN.removePrefix("(?U)").let { pattern ->
            try {
                Pattern.compile(pattern, Pattern.UNICODE_CHARACTER_CLASS)
            } catch (_: IllegalArgumentException) {
                Pattern.compile(pattern)
            }
        }

    /** `tokenizer.rules`: exception key -> its ORTH tokens. */
    private val specials: Map<String, List<String>> =
        SpacyTokenizerData.SPECIAL_SLICES.mapValues { (key, cuts) -> slice(key, cuts) }

    /** `tokenizer.rules`: exception key -> token index -> `token.norm_` override. */
    private val normsByKey: Map<String, Map<Int, String>> =
        SpacyTokenizerData.SPECIAL_NORMS.mapValues { (_, byIndex) ->
            byIndex.entries.associate { (i, norm) -> i.toInt() to norm }
        }

    /** The same keys, tokenized with special cases DISABLED — the phrases spaCy searches for. */
    private val phrasesByFirstToken: Map<String, List<List<String>>> =
        SpacyTokenizerData.SPECIAL_PHRASES.entries
            .map { (key, cuts) -> slice(key, cuts) }
            .groupBy { it.first() }

    fun tokenize(text: String): List<Token> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<MutableToken>()
        var start = 0
        var inWs = isSpacySpace(text[0])
        var i = 0
        while (i < text.length) {
            val uc = text[i]
            if (isSpacySpace(uc) != inWs) {
                if (start < i) emit(text.substring(start, i), out)
                if (uc == ' ') {
                    out.last().whitespace = true
                    start = i + 1
                } else {
                    start = i
                }
                inWs = !inWs
            }
            i++
        }
        if (start < i) {
            emit(text.substring(start), out)
            out.last().whitespace = text.last() == ' ' && !inWs
        }
        return applySpecialPhrases(out.map { Token(it.text, if (it.whitespace) " " else "", it.norm) })
    }

    private class MutableToken(
        val text: String,
        var whitespace: Boolean,
        var norm: String? = null,
    )

    /** `Tokenizer._tokenize`: split one whitespace-free span into its tokens. */
    private fun emit(
        span: String,
        out: MutableList<MutableToken>,
    ) {
        splitAffixes(span).let { (rest, prefixes, suffixes) ->
            for (p in prefixes) out.add(MutableToken(p, false))
            if (rest.isNotEmpty()) {
                val rule = specials[rest]
                if (rule != null) {
                    val norms = normsByKey[rest]
                    for ((j, t) in rule.withIndex()) out.add(MutableToken(t, false, norms?.get(j)))
                } else if (url.matcher(rest).lookingAt()) {
                    // Like `token_match`, spaCy says "no space after" here and lets the
                    // caller fix up the outermost token (`Tokenizer._attach_tokens`).
                    out.add(MutableToken(rest, false))
                } else {
                    emitInfixes(rest, out)
                }
            }
            for (s in suffixes.asReversed()) out.add(MutableToken(s, false))
        }
    }

    private fun emitInfixes(
        string: String,
        out: MutableList<MutableToken>,
    ) {
        val matcher = infix.matcher(string)
        // Collect first: spaCy's `find_infix` returns a list and only then decides.
        val matches = ArrayList<Pair<Int, Int>>()
        while (matcher.find()) matches.add(matcher.start() to matcher.end())
        if (matches.isEmpty()) {
            out.add(MutableToken(string, false))
            return
        }
        var start = 0
        for ((infixStart, infixEnd) in matches) {
            if (infixStart == 0) continue // `start_before_infixes` is always 0 upstream
            if (infixStart != start) out.add(MutableToken(string.substring(start, infixStart), false))
            if (infixStart != infixEnd) out.add(MutableToken(string.substring(infixStart, infixEnd), false))
            start = infixEnd
        }
        val tail = string.substring(start)
        if (tail.isNotEmpty()) out.add(MutableToken(tail, false))
    }

    /** `Tokenizer._split_affixes`: strip all matching prefixes/suffixes into separate tokens. */
    private fun splitAffixes(stringIn: String): Triple<String, List<String>, List<String>> {
        var string = stringIn
        val prefixes = ArrayList<String>()
        val suffixes = ArrayList<String>()
        var lastSize = 0
        while (string.isNotEmpty() && string.length != lastSize) {
            if (specials.containsKey(string)) break
            lastSize = string.length
            var prefix: String? = null
            var minusPre = ""
            val preLen = findPrefix(string)
            if (preLen != 0) {
                prefix = string.substring(0, preLen)
                minusPre = string.substring(preLen)
                if (minusPre.isNotEmpty() && specials.containsKey(minusPre)) {
                    string = minusPre
                    prefixes.add(prefix)
                    break
                }
            }
            var suffix: String? = null
            var minusSuf = ""
            val sufLen = findSuffix(string.substring(preLen))
            if (sufLen != 0) {
                suffix = string.substring(string.length - sufLen)
                minusSuf = string.substring(0, string.length - sufLen)
                if (minusSuf.isNotEmpty() && specials.containsKey(minusSuf)) {
                    string = minusSuf
                    suffixes.add(suffix)
                    break
                }
            }
            when {
                preLen != 0 && sufLen != 0 && preLen + sufLen <= string.length -> {
                    string = string.substring(preLen, string.length - sufLen)
                    prefixes.add(prefix!!)
                    suffixes.add(suffix!!)
                }

                preLen != 0 -> {
                    string = minusPre
                    prefixes.add(prefix!!)
                }

                sufLen != 0 -> {
                    string = minusSuf
                    suffixes.add(suffix!!)
                }
            }
        }
        return Triple(string, prefixes, suffixes)
    }

    private fun findPrefix(string: String): Int {
        val m = prefix.matcher(string)
        return if (m.find()) m.end() - m.start() else 0
    }

    private fun findSuffix(string: String): Int {
        val m = suffix.matcher(string)
        return if (m.find()) m.end() - m.start() else 0
    }

    /**
     * `Tokenizer._apply_special_cases`: re-join spans that the affix pass split even though
     * they are an exception key (e.g. `c.`, `):`), using the same longest-first,
     * no-shared-endpoint filter as `_filter_special_spans`.
     */
    private fun applySpecialPhrases(tokens: List<Token>): List<Token> {
        if (tokens.isEmpty()) return tokens
        val matches = ArrayList<IntArray>() // [start, end)
        for (i in tokens.indices) {
            val candidates = phrasesByFirstToken[tokens[i].text] ?: continue
            for (phrase in candidates) {
                if (i + phrase.size > tokens.size) continue
                if (phrase.indices.all { tokens[i + it].text == phrase[it] }) {
                    matches.add(intArrayOf(i, i + phrase.size))
                }
            }
        }
        if (matches.isEmpty()) return tokens

        // `len_start_cmp`: shorter first, and for equal length the later start first, so
        // walking the sorted list backwards visits the longest / leftmost spans first.
        matches.sortWith(compareBy({ it[1] - it[0] }, { -it[0] }))
        val seen = HashSet<Int>()
        val kept = ArrayList<IntArray>()
        for (idx in matches.indices.reversed()) {
            val (start, end) = matches[idx]
            if (start !in seen && (end - 1) !in seen) kept.add(matches[idx])
            for (j in start until end) seen.add(j)
        }
        kept.sortBy { it[0] }

        val byStart = kept.associateBy { it[0] }
        val out = ArrayList<Token>(tokens.size)
        var i = 0
        while (i < tokens.size) {
            val span = byStart[i]
            if (span == null) {
                out.add(tokens[i])
                i++
                continue
            }
            val (start, end) = span
            // `Span.text`: token texts joined by each non-last token's whitespace.
            val spanText =
                buildString {
                    for (k in start until end) {
                        append(tokens[k].text)
                        if (k < end - 1) append(tokens[k].whitespace)
                    }
                }
            val rule = specials[spanText]
            if (rule == null) {
                for (k in start until end) out.add(tokens[k])
            } else {
                // `_retokenize_special_spans`: rule tokens carry no whitespace; only the
                // last one inherits the span's trailing whitespace.
                val trailing = tokens[end - 1].whitespace
                val norms = normsByKey[spanText]
                for ((j, t) in rule.withIndex()) {
                    out.add(Token(t, if (j == rule.size - 1) trailing else "", norms?.get(j)))
                }
            }
            i = end
        }
        return out
    }

    private fun slice(
        key: String,
        cuts: IntArray,
    ): List<String> {
        val out = ArrayList<String>(cuts.size + 1)
        var prev = 0
        for (c in cuts) {
            out.add(key.substring(prev, c))
            prev = c
        }
        out.add(key.substring(prev))
        return out
    }

    /**
     * Python's `str.isspace()`: `Character.isWhitespace` misses the non-breaking spaces
     * (`\u00A0`, `\u2007`, `\u202F`) and `\u0085`, all of which spaCy treats as whitespace.
     */
    private fun isSpacySpace(c: Char): Boolean = c.isWhitespace() || Character.isSpaceChar(c) || c == '\u0085'
}
