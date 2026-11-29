package com.nekospeak.tts.engine.misaki

import java.text.Normalizer

/**
 * Port of the exact tokenizer `misaki/vi.py` uses:
 *
 * ```python
 * from underthesea.pipeline.word_tokenize import tokenize, regex_tokenize
 * ```
 *
 * `underthesea.pipeline.word_tokenize.tokenize` is the *regex* tokenizer
 * (`regex_tokenize.tokenize`), not the CRF word segmenter — it splits on a single
 * combined regular expression and then:
 *
 * 1. `normalize_characters_in_text` (NFC + the `character_map` replacements) on the
 *    whole text,
 * 2. `token_normalize` on every token shorter than 7 characters (which itself
 *    re-applies character normalization and then the 2904-entry `token_map`).
 *
 * The combined regex and both maps are dumped from the executed upstream package by
 * `scripts/g2p/gen_vi_fixtures.py`, so no table is hand-copied.
 */
internal object ViRegexTokenizer {
    fun normalizeCharactersInText(
        text: String,
        characterMap: Map<String, String>,
    ): String {
        var normalized = Normalizer.normalize(text, Normalizer.Form.NFC)
        for ((from, to) in characterMap) normalized = normalized.replace(from, to)
        return normalized
    }

    fun tokenize(
        text: String,
        data: ViData,
    ): List<String> {
        val normalized = normalizeCharactersInText(text, data.characterMap)
        return data.tokenizerPattern
            .findAll(normalized)
            .map { tokenNormalize(it.value, data) }
            .toList()
    }

    private fun tokenNormalize(
        token: String,
        data: ViData,
    ): String {
        if (token.length > 6) return token
        val normalized = normalizeCharactersInText(token, data.characterMap)
        return data.tokenMap[normalized] ?: normalized
    }
}
