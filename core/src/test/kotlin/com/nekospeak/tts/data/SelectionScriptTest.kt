package com.nekospeak.tts.data

import org.junit.Assert.*
import org.junit.Test

class SelectionScriptTest {
    private fun lang(t: String, c: String? = null, confidence: Float = 0f, r: String = "eng") =
        SelectionScript.choose(SelectionScript.candidates(t), c, confidence, r, "en")

    @Test
    fun incompatibleEnglishCannotOverrideTamil() {
        assertEquals("ta", lang("17. காதலித்து கெட்டு போ.", "en", 1f))
        assertEquals("ta", lang("அதிகம் பேசு"))
    }

    @Test
    fun sharedScriptUsesLanguageEvidence() {
        assertEquals("mr", lang("मुलांनी शाळेत जाऊन पुस्तके वाचली.", "mr", .91f))
        assertEquals("as", lang("আজি ৰাতিপুৱা", "as", .9f))
        assertEquals("fr", lang("Nous lisons une histoire.", "fr", .95f))
        assertEquals("ru", lang("Сегодня", "en", .99f))
        assertEquals("ja", lang("日本語です"))
        assertEquals("es", lang("Ana", null, 0f, "spa"))
    }

    @Test
    fun neutralInputKeepsLocale() {
        assertEquals("ta", lang("123…", r = "tam"))
    }
}
