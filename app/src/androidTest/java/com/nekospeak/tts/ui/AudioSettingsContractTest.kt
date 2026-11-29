package com.nekospeak.tts.ui

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.audio.NekoAudioStream
import com.nekospeak.tts.ui.screens.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AudioSettingsContractTest {
    @get:Rule val ui = createComposeRule()

    @Test fun oneGestureChangesOneAudioPreference() {
        var streams = 0; var toggles = 0
        ui.setContent {
            var stream by remember { mutableStateOf(NekoAudioStream.MEDIA) }
            var speaker by remember { mutableStateOf(false) }
            AudioOutputContent(stream, speaker, {}, { streams++; stream = it }, { toggles++; speaker = it })
        }
        ui.onNodeWithText("Media volume").assertIsSelected()
        ui.onNodeWithText("Call volume").performScrollTo().performClick().assertIsSelected()
        ui.onNodeWithText("Prefer loudspeaker for call volume").performScrollTo().performClick().assertIsOn()
        ui.runOnIdle { assertEquals(1, streams); assertEquals(1, toggles) }
    }

    @Test fun refusedAndMissingPlatformActivitiesAreNonFatal() {
        val attempted = mutableListOf<String?>()
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            override fun startActivity(intent: Intent) {
                attempted += intent.action
                if (intent.action == android.provider.Settings.ACTION_SETTINGS) throw SecurityException("managed device")
                throw ActivityNotFoundException()
            }
        }
        assertFalse(openTtsSettings(context)); assertFalse(openBatterySettings(context))
        assertEquals(listOf("com.android.settings.TTS_SETTINGS", android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), attempted)
    }
}
