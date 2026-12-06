package com.nekospeak.tts.service

import org.junit.Assert.*
import org.junit.Test

class ReaderInventoryLocaleTest {
    @Test
    fun kokoroClaimsOnlyInstalledFamilies() {
        val locales =
            ReaderLocales.locales(
                    "kokoro_v1.0",
                    listOf("af_heart", "zf_xiaobei", "vf_fixture", "xx_future"),
                )
                .map { it.language }
                .toSet()
        assertEquals(setOf("en", "zh", "vi"), locales)
        assertTrue(ReaderLocales.locales("unregistered").isEmpty())
    }

    @Test
    fun paradeeKeepsNonEnglishPresets() {
        assertEquals(
            setOf("en", "fr", "es", "hi"),
            ReaderLocales.locales("paradee_v1.3_en").map { it.language }.toSet(),
        )
    }
}
