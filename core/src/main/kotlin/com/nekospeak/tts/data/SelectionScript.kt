package com.nekospeak.tts.data

import java.lang.Character.UnicodeScript
import java.util.Locale

/**
 * Script rules reject incompatible locale hints. The bundled language identifier resolves shared
 * scripts.
 */
object SelectionScript {
    private val byScript =
        mapOf(
                "LATIN" to
                    "en fr de es it pt pl nl sv da fi cs hu ro sk sl hr lt lv et tr vi id af sq az bs ca cy eo eu ga gl ht hu is la ms mt no nb nn sw tl uz",
                "CYRILLIC" to "ru uk bg be kk ky mk mn sr",
                "ARABIC" to "ar fa ur ps sd ku",
                "DEVANAGARI" to "hi mr ne",
                "BENGALI" to "bn as",
                "HAN" to "zh ja",
                "TAMIL" to "ta",
                "TELUGU" to "te",
                "GUJARATI" to "gu",
                "GURMUKHI" to "pa",
                "MALAYALAM" to "ml",
                "KANNADA" to "kn",
                "ORIYA" to "or",
                "HANGUL" to "ko",
                "GREEK" to "el",
                "HEBREW" to "he",
                "THAI" to "th",
                "SINHALA" to "si",
                "ARMENIAN" to "hy",
                "GEORGIAN" to "ka",
                "ETHIOPIC" to "am",
                "MYANMAR" to "my",
                "KHMER" to "km",
                "LAO" to "lo",
                "TIBETAN" to "bo",
            )
            .mapValues { it.value.split(" ") }
    private val iso3 =
        Locale.getISOLanguages().associateBy {
            runCatching { Locale.forLanguageTag(it).isO3Language }.getOrDefault("")
        }

    fun normalize(tag: String?): String? {
        val base =
            tag?.trim()?.replace('_', '-')?.substringBefore('-')?.lowercase(Locale.ROOT)
                ?: return null
        return when (base) {
            "cmn",
            "zho",
            "chi" -> "zh"
            "in" -> "id"
            "iw" -> "he"
            else -> if (base.length == 2) base else iso3[base]
        }
    }

    fun candidates(text: String): List<String> {
        val counts = mutableMapOf<UnicodeScript, Int>()
        var i = 0
        while (i < text.length) {
            val c = text.codePointAt(i)
            i += Character.charCount(c)
            if (Character.isLetter(c)) {
                val s = UnicodeScript.of(c)
                counts[s] = (counts[s] ?: 0) + 1
            }
        }
        val kana = (counts[UnicodeScript.HIRAGANA] ?: 0) + (counts[UnicodeScript.KATAKANA] ?: 0)
        val han = counts[UnicodeScript.HAN] ?: 0
        val dominant = counts.maxByOrNull { it.value } ?: return emptyList()
        if (kana > 0 && kana + han >= dominant.value) return listOf("ja")
        if (
            (counts[UnicodeScript.HANGUL] ?: 0) > 0 &&
                (counts[UnicodeScript.HANGUL] ?: 0) + han >= dominant.value
        )
            return listOf("ko")
        // Distinctive Assamese letters are stronger evidence than a generic Bengali prediction.
        if (dominant.key == UnicodeScript.BENGALI && text.any { it == 'ৰ' || it == 'ৱ' })
            return listOf("as")
        return byScript[dominant.key.name].orEmpty()
    }

    fun choose(
        allowed: List<String>,
        classified: String?,
        confidence: Float,
        requested: String?,
        saved: String?,
    ): String? {
        if (allowed.isEmpty()) return normalize(requested) ?: normalize(saved)
        val detected = normalize(classified)
        if (confidence >= 0.55f && detected in allowed) return detected
        return listOfNotNull(normalize(requested), normalize(saved)).firstOrNull { it in allowed }
            ?: allowed.first()
    }
}
