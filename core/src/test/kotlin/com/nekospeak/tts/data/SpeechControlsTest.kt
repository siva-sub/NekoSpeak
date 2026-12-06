package com.nekospeak.tts.data

import org.junit.Assert.*
import org.junit.Test

class SpeechControlsTest {
    @Test
    fun exposesOnlyControlsConsumedByRegisteredEngines() {
        val families = SpeechModelIdentity.entries
        assertEquals(
            setOf(SpeechModelIdentity.Kokoro, SpeechModelIdentity.Kitten),
            families.filter { it.hasTokenBuffer }.toSet(),
        )
        assertEquals(
            setOf(
                SpeechModelIdentity.Kokoro,
                SpeechModelIdentity.Mithi,
                SpeechModelIdentity.IndicTiny,
                SpeechModelIdentity.Supertonic,
                SpeechModelIdentity.Kitten,
                SpeechModelIdentity.Kitten2,
                SpeechModelIdentity.ParadeeEnglish,
                SpeechModelIdentity.LegacyPiper,
                SpeechModelIdentity.PiperVoice,
            ),
            families.filter { it.hasPreviewSpeed }.toSet(),
        )
        assertFalse(SpeechModelIdentity.Unknown.hasThreadSetting)
        assertFalse(SpeechModelIdentity.ParadeeEnglish.hasThreadSetting)
        assertFalse(SpeechModelIdentity.Moss.hasThreadSetting)
        assertTrue(SpeechModelIdentity.Supertonic.hasThreadSetting)
        assertTrue(SpeechModelIdentity.Pocket.hasThreadSetting)
    }
}
