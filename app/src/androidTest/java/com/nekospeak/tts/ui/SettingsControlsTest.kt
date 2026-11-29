package com.nekospeak.tts.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.PrefsManager
import com.nekospeak.tts.ui.screens.SettingsScreen
import com.nekospeak.tts.ui.screens.settings.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SettingsControlsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun missingModelOpensDownloadsWithoutSelectingAndEachChoiceHasOneClickTarget() {
        val chosen = mutableListOf<String>(); var downloads = 0; var voices = 0
        ui.setContent { SpeechSelection(listOf(EngineChoice("a", "Ready", "Installed", true),
            EngineChoice("b", "Not installed", "Optional", false)), "a", "Voice: Amy",
            { chosen += it.id }, { voices++ }, { downloads++ }) }
        ui.onNodeWithText("Ready").assertIsSelected().performClick()
        ui.onNodeWithText("Not installed").assertIsNotSelected().performClick()
        ui.onNodeWithText("Choose voice").performClick()
        ui.runOnIdle { assertEquals(listOf("a"), chosen); assertEquals(1, downloads); assertEquals(1, voices) }
    }

    @Test fun kokoroTuningIsCollapsedAndDoesNotWriteTheClampedBufferOnOpen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = context.getSharedPreferences("nekospeak_prefs", 0)
        val before = store.all
        try {
            store.edit().putString("current_model", "kokoro_v1.0").putInt("stream_token_size", 350).commit()
            val prefs = PrefsManager(context)
            ui.setContent { SettingsScreen(rememberNavController()) }
            ui.onNodeWithText("Preview speaking speed").assertDoesNotExist()
            ui.onNodeWithText("Stream Buffer:", substring = true).assertDoesNotExist()
            ui.onNodeWithText("Advanced speech controls").performScrollTo().performClick()
            ui.onNodeWithText("Stream Buffer: 150 tokens").performScrollTo().assertIsDisplayed()
            assertEquals(350, prefs.streamTokenSize)
            ui.onNode(hasText("Auto") and hasClickAction()).performScrollTo().performClick()
            assertEquals(0, prefs.streamTokenSize)
            ui.onNodeWithText("Piper (ONNX)").performScrollTo().performClick()
            ui.onNodeWithText("Preview speaking speed").assertExists()
            ui.onNodeWithText("Stream Buffer:", substring = true).assertDoesNotExist()
            assertEquals("piper_en_US-amy-low", prefs.currentModel)
            assertEquals("en_US-amy-low", prefs.currentVoice)
        } finally {
            val edit = store.edit()
            for (key in listOf("current_model", "current_voice", "stream_token_size")) {
                when (val value = before[key]) { null -> edit.remove(key); is String -> edit.putString(key, value); is Int -> edit.putInt(key, value) }
            }
            edit.commit()
        }
    }
}
