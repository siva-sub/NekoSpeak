package com.nekospeak.tts.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ShellNavigationTest {
    @get:Rule val ui = createComposeRule()

    @Test fun oldNanoPreferenceOpensReplacementBankWithoutSelectingAnUnrelatedLegacySpeaker() {
        val store = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("nekospeak_prefs", 0)
        val before = store.all
        try {
            store.edit().putBoolean("onboarding_complete", true).putString("current_model", "kitten_nano")
                .putString("current_voice", "expr-voice-3-m").commit()
            ui.setContent { MainScreen() }
            ui.waitUntil(15000) { ui.onAllNodesWithTag("voice-catalog").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("voice-catalog").performScrollToNode(hasText("Eleanor"))
            ui.onNodeWithTag("tab:voices").assertIsSelected()
            assertEquals("kitten2:en:eleanor", store.getString("current_voice", null))
            assertEquals("kitten2_nano_en", store.getString("current_model", null))
        } finally {
            val edit = store.edit()
            for (key in listOf("current_model", "current_voice", "onboarding_complete")) {
                when (val value = before[key]) { null -> edit.remove(key); is String -> edit.putString(key, value); is Boolean -> edit.putBoolean(key, value) }
            }
            edit.commit()
        }
    }

    @Test fun onboardingExitsToTheVoiceTabAndDownloadsReturnToSettings() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = context.getSharedPreferences("nekospeak_prefs", 0)
        val before = store.all
        try {
            store.edit().putBoolean("onboarding_complete", false).commit()
            ui.setContent { MainScreen() }
            ui.onNodeWithTag("tab:voices").assertDoesNotExist()
            ui.onNodeWithText("Piper · Amy (US English)").performScrollTo().performClick()
            ui.onNodeWithText("Next").performClick()
            ui.onNodeWithText("2. Choose Starter Voice").assertIsDisplayed()
            ui.onNodeWithText("Next").performClick()
            ui.onNodeWithText("Get Started").performClick()
            ui.onNodeWithTag("tab:voices").assertIsSelected()
            ui.onNodeWithTag("tab:settings").performClick()
            ui.onNodeWithText("Manage Models & Downloads").performScrollTo().performClick()
            ui.onNodeWithText("Downloads").assertIsDisplayed()
            ui.onNodeWithTag("tab:settings").assertDoesNotExist()
            androidx.test.espresso.Espresso.pressBack()
            ui.onNodeWithTag("tab:settings").assertIsSelected()
            ui.onNodeWithText("Choose voice").performScrollTo().performClick()
            ui.onNodeWithTag("tab:voices").assertIsSelected()
        } finally {
            val edit = store.edit()
            for (key in listOf("current_model", "current_voice", "onboarding_complete")) {
                when (val value = before[key]) { null -> edit.remove(key); is String -> edit.putString(key, value); is Boolean -> edit.putBoolean(key, value) }
            }
            edit.commit()
        }
    }
}
