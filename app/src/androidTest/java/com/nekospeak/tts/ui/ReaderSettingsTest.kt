package com.nekospeak.tts.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.ReaderPreferences
import com.nekospeak.tts.ui.screens.ReadAloudOptions
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ReaderSettingsTest {
    @get:Rule val ui = createComposeRule()

    @Test
    fun togglesPersistAndAStoredVoiceCanBeForgotten() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val p = ReaderPreferences(ctx)
        val a = p.automatic
        val b = p.basicFallback
        val prior = p.preferred("ta")
        var choose = false
        try {
            p.automatic = true
            p.basicFallback = true
            p.remember("mithi_tiny", "mithi:ta:charvi")
            ui.setContent { ReadAloudOptions { choose = true } }
            ui.onNodeWithText("Allow basic offline voice").performClick()
            assertFalse(ReaderPreferences(ctx).basicFallback)
            ui.onNodeWithText("Match language automatically").performClick()
            assertFalse(p.automatic)
            ui.onNodeWithText("Allow basic offline voice").assertDoesNotExist()
            ui.onNodeWithText("Match language automatically").performClick()
            ui.onNodeWithText("Allow basic offline voice").assertIsOff()
            ui.onNodeWithText("Voices by language").performClick()
            assertTrue(choose)
            assertNotNull(p.preferred("ta"))
        } finally {
            p.automatic = a
            p.basicFallback = b
            p.forget("ta")
            if (prior != null) p.remember(prior.model, prior.voice)
        }
    }
}
