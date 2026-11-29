package com.nekospeak.tts.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import com.nekospeak.tts.ui.screens.LeaveDownloadsDialog
import com.nekospeak.tts.ui.screens.ModelCard
import com.nekospeak.tts.ui.screens.ModelManagerScreen
import com.nekospeak.tts.ui.screens.PiperVoiceCard
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ModelCardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun searchHasAnEmptyStateAndCanBeCleared() {
        compose.setContent { MaterialTheme { ModelManagerScreen(rememberNavController()) } }
        compose.onNodeWithText("Search downloads").performTextInput("zzzznomatch")
        compose.onNodeWithText("No matching downloads.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Clear").performClick()
        compose.onNodeWithText("Speech engines").assertExists()
        compose.onNodeWithText("Search downloads").performTextInput("Amy")
        compose.onNodeWithText("Amy (English, US) is included.", substring = true).assertExists()
    }

    @Test fun piperRemovalRequiresExplicitConfirmation() {
        var removals = 0
        compose.setContent { MaterialTheme { PiperVoiceCard("Voice A", "voice_a", "English", 1024L) { removals++ } } }
        compose.onNodeWithContentDescription("Remove Voice A").performClick()
        compose.onNodeWithText("Keep").performClick()
        assertEquals(0, removals)
        compose.onNodeWithContentDescription("Remove Voice A").performClick()
        compose.onNodeWithText("Remove").performClick()
        assertEquals(1, removals)
    }

    @Test fun leavingDownloadsRequiresAnExplicitChoice() {
        var stops = 0
        var stays = 0
        compose.setContent { LeaveDownloadsDialog(onStay = { stays++ }, onLeave = { stops++ }) }
        compose.onNodeWithText("Keep downloading").performClick()
        assertEquals(1, stays)
        assertEquals(0, stops)
        compose.onNodeWithText("Stop and leave").performClick()
        assertEquals(1, stops)
    }

    @Test fun downloadOffersCancelInsteadOfAnotherDownload() {
        var cancellations = 0
        compose.setContent {
            MaterialTheme {
                ModelCard("Kokoro", "Preset voices", false, true, .5f, "", {}, {}, { cancellations++ })
            }
        }
        compose.onNodeWithText("Downloading 50%").assertIsDisplayed()
        compose.onNodeWithText("Download").assertDoesNotExist()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, cancellations)
    }

    @Test fun unknownSizeShowsFileAndBytesInsteadOfFalsePercentage() {
        val file = com.nekospeak.tts.data.ModelFileProgress("weights.onnx", 2, 3, 2, 8192, null)
        compose.setContent { ModelCard("Engine", "", false, true, 0f, "", {}, {}, file = file) }
        compose.onNodeWithText("File 2 of 3: weights.onnx").assertIsDisplayed()
        compose.onNodeWithText("Retry attempt 2").assertIsDisplayed()
        compose.onNodeWithText("8 KB · total size unknown").assertIsDisplayed()
        compose.onNodeWithText("%", substring = true).assertDoesNotExist()
    }

    @Test fun errorAndRetryFitNarrowCardAtLargeFont() {
        val error = "Cannot finalize model; check free storage"
        var retries = 0
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                    Box(Modifier.width(320.dp)) {
                        ModelCard("English word pronunciation", "Not a speech engine.", false, false, 0f, error, { retries++ }, {})
                    }
                }
            }
        }
        compose.onNodeWithText(error).assertIsDisplayed()
        compose.onNodeWithText("Retry").assertIsDisplayed().performClick()
        assertEquals(1, retries)
    }
}
