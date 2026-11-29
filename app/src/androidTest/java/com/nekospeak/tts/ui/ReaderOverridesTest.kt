package com.nekospeak.tts.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.*
import com.nekospeak.tts.ui.screens.ReaderOverridesScreen
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ReaderOverridesTest {
    @get:Rule val ui = createComposeRule()

    @Test
    fun selectModelAndVoicePauseResumeResetWithoutChangingGlobal() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val p = ReaderPreferences(ctx)
        val global = PrefsManager.forApp(ctx)
        val original = global.currentModel to global.currentVoice
        val old = p.preferred("ta")
        val enabled = p.enabled("ta")
        try {
            p.forget("ta")
            ui.setContent { ReaderOverridesScreen({}, {}) }
            ui.waitUntil(10000) {
                ui.onAllNodesWithText("Choose language").fetchSemanticsNodes().isNotEmpty()
            }
            ui.onNodeWithText("Choose language").performClick()
            ui.onNodeWithText("Find language").performTextInput("Tam")
            ui.onNodeWithText("Tamil").performClick()
            ui.onNodeWithText("Override recommendation").performClick()
            ui.onNodeWithText("Match and compare voices").performClick()
            ui.onNodeWithText("Same speaker").performClick()
            ui.onNodeWithText("Voice type").performClick()
            ui.onNodeWithText("All").performClick()
            ui.onNodeWithText("Hear reference").assertExists()
            ui.onNodeWithText("Hear candidate").assertExists()
            ui.onNodeWithText("Close").performClick()
            ui.onNodeWithText("Model:", substring = true).performClick()
            val mi = ModelRepository.speechModels.first { it.id == "mithi_tiny" }
            ui.onNodeWithText(mi.name).performClick()
            ui.onNodeWithText("Voice:", substring = true).performClick()
            val speaker =
                VoiceDefinitions.getVoicesForModel("mithi_tiny").first {
                    it.id == "mithi:ta:charvi"
                }
            ui.onNodeWithText(speaker.name).performClick()
            ui.onNodeWithText("Save and enable override").performClick()
            assertEquals(ReaderVoiceChoice("mithi_tiny", speaker.id), p.active("ta"))
            ui.onNodeWithText("Pause override").performClick()
            assertNull(p.active("ta"))
            assertNotNull(p.preferred("ta"))
            ui.onNodeWithText("Enable override").performClick()
            assertNotNull(p.active("ta"))
            ui.onNodeWithText("Reset to automatic").performClick()
            assertNull(p.preferred("ta"))
            assertEquals(original, global.currentModel to global.currentVoice)
        } finally {
            p.forget("ta")
            if (old != null) {
                p.remember(old.model, old.voice)
                p.setEnabled("ta", enabled)
            }
        }
    }
}
