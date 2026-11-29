package com.nekospeak.tts.engine.misaki

/**
 * eSpeak → Misaki phoneme-inventory mapping.
 *
 * eSpeak's IPA output uses a different (larger) symbol inventory than the Misaki
 * inventory that Kokoro/Kitten models were trained on. Feeding raw eSpeak output
 * into those models drops or distorts phones. Upstream misaki solves this in
 * `misaki/espeak.py` with two post-processing pipelines, ported here verbatim
 * (same tables, same application order):
 *
 *  - [english] — `EspeakFallback`: English OOV fallback (E2M table, syllabic
 *    consonants, per-dialect fixes, version-compat ɾ→T / ʔ→t).
 *  - [generic] — `EspeakG2P`: non-English frontends (diphthong e2m table,
 *    tie/hyphen cleanup, optional v2.0 nasal-vowel table).
 *
 * Cross-checked against the independent Swift port (Otosaku/KokoroTTS-iOS
 * `G2PSimple.swift` / `G2PEn.swift`) which uses the same tables.
 *
 * IMPORTANT: apply this ONLY on misaki-inventory call sites (Phonemizer's G2P
 * fallbacks for Kokoro/Kitten). Piper needs RAW eSpeak phonemes — its
 * `phonemeIdMap` is the eSpeak inventory (piper-phonemize convention). Do not
 * route Piper through this mapper.
 */
object EspeakG2pMapping {
    /** `EspeakFallback.E2M` — applied longest-key-first (upstream sorts by -len). */
    private val EN_E2M: List<Pair<String, String>> =
        listOf(
            "ʔˌn\u0329" to "ʔn",
            "ʔn\u0329" to "ʔn",
            "a^ɪ" to "I",
            "a^ʊ" to "W",
            "d^ʒ" to "ʤ",
            "e^ɪ" to "A",
            "e" to "A",
            "t^ʃ" to "ʧ",
            "ɔ^ɪ" to "Y",
            "ə^l" to "ᵊl",
            "ʲo" to "jo",
            "ʲə" to "jə",
            "ʲ" to "",
            "ɚ" to "əɹ",
            "r" to "ɹ",
            "x" to "k",
            "ç" to "k",
            "ɐ" to "ə",
            "ɬ" to "l",
            "\u0303" to "",
        ).sortedByDescending { it.first.length }

    /** Upstream `EspeakFallback.__call__` British fixes. */
    private val EN_GB_FIXES =
        listOf(
            "e^ə" to "ɛː",
            "iə" to "ɪə",
            "ə^ʊ" to "Q",
        )

    /** Upstream `EspeakFallback.__call__` American fixes (incl. length-mark drop). */
    private val EN_US_FIXES =
        listOf(
            "o^ʊ" to "O",
            "ɜːɹ" to "ɜɹ",
            "ɜː" to "ɜɹ",
            "ɪə" to "iə",
            "ː" to "",
        )

    /**
     * `EspeakG2P.e2m` — non-English affricate/diphthong ties.
     *
     * NOTE the ordering difference from [EN_E2M]: `EspeakFallback` sorts its table by
     * `-len(key)` (longest first), but `EspeakG2P` does a **plain
     * `sorted(self.e2m.items())`** — lexicographic by key. Applied below exactly as
     * upstream does, i.e. one global lexicographic sort over the merged map.
     */
    private val GENERIC_E2M: Map<String, String> =
        mapOf(
            "a^ɪ" to "I",
            "a^ʊ" to "W",
            "d^z" to "ʣ",
            "d^ʒ" to "ʤ",
            "e^ɪ" to "A",
            "o^ʊ" to "O",
            "ə^ʊ" to "Q",
            "s^s" to "S",
            "t^s" to "ʦ",
            "t^ʃ" to "ʧ",
            "ɔ^ɪ" to "Y",
        )

    /**
     * `EspeakG2P` v2.0 nasal-vowel table (Kokoro v2 / misaki 2.0 voices only).
     *
     * CRITICAL fidelity note: upstream keys are DECOMPOSED (base char + U+0303
     * combining tilde), not precomposed codepoints — "õ" (U+00F5) would NOT match
     * upstream's "o\u0303". Written with explicit escapes so a normalizing editor
     * can never silently break the mapping.
     */
    private val GENERIC_V2_NASALS: Map<String, String> =
        mapOf(
            "\u0153\u0303" to "B", // œ + tilde
            "\u0254\u0303" to "C", // ɔ + tilde
            "\u0251\u0303" to "D", // ɑ + tilde
            "\u025b\u0303" to "E", // ɛ + tilde
            "\u028a\u0303" to "V", // ʊ + tilde
            "u\u0303" to "U", // u + tilde
            "o\u0303" to "X", // o + tilde
            "\u0250\u0303" to "Z", // ɐ + tilde
        )

    /** Upstream: `re.sub(r'(\S)\u0329', r'ᵊ\1', ps)` — syllabic consonant → pre-fixed ᵊ. */
    private val SYLLABIC_RE = Regex("(\\S)\u0329")

    /**
     * `EspeakFallback.__call__` — English OOV words.
     *
     * @param raw eSpeak IPA output (tie='^' style)
     * @param british GB vs US dialect fixes
     * @param version2 misaki `version == '2.0'` keeps ɾ/ʔ (Kokoro uses the
     *   compatibility mapping ɾ→T, ʔ→t, i.e. `version2 = false` by default)
     */
    fun english(
        raw: String,
        british: Boolean,
        version2: Boolean = false,
    ): String {
        var ps = raw
        for ((old, new) in EN_E2M) ps = ps.replace(old, new)
        // Syllabic consonants, then drop residual syllabic markers.
        ps = SYLLABIC_RE.replace(ps) { "ᵊ" + it.groupValues[1] }
        ps = ps.replace("\u0329", "")
        for ((old, new) in if (british) EN_GB_FIXES else EN_US_FIXES) ps = ps.replace(old, new)
        // Upstream note: 'o'→'ɔ' for espeak < 1.52 outputs. Harmless on newer builds
        // (they already emit ɔ) and required for parity.
        ps = ps.replace("o", "ɔ")
        if (!version2) ps = ps.replace("ɾ", "T").replace("ʔ", "t")
        return ps.replace("^", "")
    }

    /**
     * `EspeakG2P.__call__` post-processing — non-English frontends.
     *
     * @param raw eSpeak IPA output (tie='^' style)
     * @param version2 apply the misaki 2.0 table (nasal vowels, keep hyphens,
     *   drop chr(809)/chr(810) markers)
     */
    fun generic(
        raw: String,
        version2: Boolean = false,
    ): String {
        // Upstream builds ONE map (base + nasals for v2) and sorts it lexicographically:
        //   self.e2m.update({...}); self.e2m = sorted(self.e2m.items())
        // Kotlin's String natural order compares UTF-16 code units, which matches Python's
        // code-point order for every key here (all BMP), so the iteration order is identical.
        val merged = if (version2) GENERIC_E2M + GENERIC_V2_NASALS else GENERIC_E2M
        var ps = raw
        for ((old, new) in merged.entries.sortedBy { it.key }) ps = ps.replace(old, new)
        // Delete any remaining tie characters.
        ps = ps.replace("^", "")
        if (version2) {
            // Upstream: ps.replace(chr(809),'').replace(chr(810),'') THEN
            // re.sub(r'(\S)\u0329', r'ᵊ\1', ps). chr(809) is U+0329, so the regex can
            // never match — it is dead code upstream. Kept verbatim (never fires) so a
            // future upstream fix is a one-line change to detect.
            ps = ps.replace("\u0329", "").replace("\u032A", "")
            ps = SYLLABIC_RE.replace(ps) { "ᵊ" + it.groupValues[1] }
        } else {
            ps = ps.replace("-", "")
        }
        return ps
    }

    /**
     * `EspeakG2P.__call__` input pre-processing (text side): angles→curly quotes,
     * parentheses→angles. Call before eSpeak for non-English tokens that may carry
     * punctuation. The inverse is applied by the caller via [restoreParens].
     */
    fun protectPunctuation(text: String): String =
        text
            .replace("«", "\u201C")
            .replace("»", "\u201D")
            .replace("(", "«")
            .replace(")", "»")

    // The native API discards clause punctuation. Keep boundaries around clauses, not
    // around words; a whole accented word, numeric separator, apostrophe or hyphen
    // must reach eSpeak intact. Leave internal dots alone (decimals/abbreviations).
    private val clauseBoundary = Regex("[!?¿¡;…।]|(?<![0-9])[:,]|[:,](?![0-9])|[.]$|[«»“”]")

    fun withClausePunctuation(text: String, phonemize: (String) -> String): String {
        val boundaries = clauseBoundary.findAll(text).iterator()
        if (!boundaries.hasNext()) return phonemize(text)
        return buildString {
            fun segment(from: Int, to: Int) {
                if (from >= to) return
                val part = text.substring(from, to)
                if (part.isBlank()) { append(part); return }
                if (part.first().isWhitespace()) append(' ')
                append(phonemize(part.trim()))
                if (part.last().isWhitespace()) append(' ')
            }
            var start = 0
            for (match in boundaries) {
                segment(start, match.range.first)
                append(match.value)
                start = match.range.last + 1
            }
            segment(start, text.length)
        }.trim()
    }

    /** Angles back to parentheses (upstream tail of `EspeakG2P.__call__`). */
    fun restoreParens(text: String): String = text.replace("«", "(").replace("»", ")")
}
