package com.nekospeak.tts.data

import org.junit.Assert.*
import org.junit.Test

class ReaderVoicesTest {
    @Test fun countryThenLanguageThenSavedThenFirstThenDefault() {
        val voices = listOf("fr_FR-siwis-medium", "bf_isabella", "af_heart")
        assertEquals("af_heart", ReaderVoices.defaultVoice("eng", "US", voices, voices[0]))
        assertEquals("bf_isabella", ReaderVoices.defaultVoice("eng", "GBR", voices, "af_heart"))
        assertEquals("af_heart", ReaderVoices.defaultVoice("eng", "SGP", voices, "af_heart"))
        assertEquals("bf_isabella", ReaderVoices.defaultVoice("en", "AU", voices, voices[0]))
        assertEquals("af_heart", ReaderVoices.defaultVoice(null, null, voices, "af_heart"))
        assertEquals(voices[0], ReaderVoices.defaultVoice("xx", null, voices, "missing"))
        assertEquals("af_heart", ReaderVoices.defaultVoice("en", "US", emptyList(), "missing"))
    }

    @Test fun preservesAdvertisedLocalesAndSynthesisLanguageTags() {
        for (id in listOf("kitten2:en:eleanor", "phonon:en:default")) {
            assertEquals(java.util.Locale.US, ReaderVoices.voiceIdToLocale(id))
            assertEquals("en-us", ReaderVoices.voiceIdToLanguageTag(id))
        }
        assertEquals("es-es", ReaderVoices.voiceIdToLanguageTag("em_alex"))
        val locales = ReaderVoices.supportedLanguages
        assertEquals(45, locales.distinct().size)
        assertEquals("eng-USA", locales.first().let { "${it.isO3Language}-${it.isO3Country}" })
        assertEquals("vi-vn", ReaderVoices.voiceIdToLanguageTag("vf_example"))
        assertEquals("zh-yue", ReaderVoices.normalizeLanguage("zh_Hant"))
        assertEquals("he", ReaderVoices.normalizeLanguage("iw"))
    }
}
