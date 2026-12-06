package com.nekospeak.tts.data

import org.junit.Assert.*
import org.junit.Test

class SetupLanguagesTest {
    @Test
    fun actualVoiceMatchesEveryOfferedLanguage() {
        for (lang in SetupLanguages.codes) {
            val choices = SetupLanguages.choices(lang)
            assertTrue(lang, choices.isNotEmpty())
            for (c in choices) {
                assertTrue("$lang $c", SpeechModelDefaults.acceptsVoice(c.modelId, c.voiceId))
                assertEquals("$lang $c", lang, ReaderVoices.voiceIdToLocale(c.voiceId).language)
            }
        }
    }

    @Test
    fun keepsSmallStartersAndNoSilentEnglishFallback() {
        assertEquals(EngineSelection.BUNDLED_PIPER, SetupLanguages.choices("en-SG").first().modelId)
        assertEquals("indic_tiny_ta", SetupLanguages.choices("tam_IN").first().modelId)
        assertTrue(SetupLanguages.choices("fil").isEmpty())
        assertFalse(SetupLanguages.choices("as").any { it.modelId.startsWith("mithi_") })
    }
}
