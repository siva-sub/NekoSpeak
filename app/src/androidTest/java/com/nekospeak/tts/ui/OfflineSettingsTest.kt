package com.nekospeak.tts.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.navigation.compose.rememberNavController
import com.nekospeak.tts.data.DistributionModels
import com.nekospeak.tts.ui.screens.SettingsScreen
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class OfflineSettingsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun showsBundledVoiceSelectionWithoutCatalogOrCloneControls() {
        assumeTrue(DistributionModels.offlineOnly)
        ui.setContent { SettingsScreen(rememberNavController()) }
        ui.onNodeWithText("Choose a bundled voice").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Piper (ONNX)").assertDoesNotExist()
        ui.onNodeWithText("Manage Models & Downloads").assertDoesNotExist()
        ui.onNodeWithText("Clone a Reverb voice").assertDoesNotExist()
        ui.onNodeWithText("Choose a Phonon voice").assertDoesNotExist()
        ui.onNodeWithText("Android text-to-speech settings").performScrollTo().assertIsDisplayed()
    }
}
