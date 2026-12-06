package com.nekospeak.tts.ui

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.compose.rememberNavController
import com.nekospeak.tts.data.DistributionModels
import com.nekospeak.tts.data.ModelFileProgress
import com.nekospeak.tts.ui.screens.OnboardingScreen
import com.nekospeak.tts.ui.screens.VoicesScreen
import com.nekospeak.tts.ui.screens.onboarding.StarterDownloads
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class FdroidVoicesTest {
    @get:Rule val compose = createComposeRule()

    @Before fun requireOfflineBuild() = assumeTrue(DistributionModels.offlineOnly)

    @Test fun missingBundledBankCannotOfferOrStartADownload() {
        val missing = object : StarterDownloads {
            override fun installed(context: Context, id: String) = false
            override suspend fun transfer(context: Context, id: String, progress: (ModelFileProgress) -> Unit): String? =
                error("The offline build must not attempt a transfer")
        }
        compose.setContent { OnboardingScreen(rememberNavController(), missing) }
        compose.onNodeWithText("Paradee 8M v1.3").assertExists()
        compose.onNodeWithText("Voice bank unavailable", substring = true).assertExists()
        compose.onNodeWithText("Other models for this language").assertDoesNotExist()
        compose.onNodeWithText("Download & continue").assertDoesNotExist()
        compose.onNodeWithText("Continue").assertIsNotEnabled()
    }

    @Test fun voicesShowOnlyTheEightReadyPresetsAndNoCloneOrDownloadActions() {
        compose.setContent { VoicesScreen(rememberNavController()) }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("8 shown · 8 ready").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Create or import a voice").assertDoesNotExist()
        compose.onNodeWithContentDescription("Download Voice").assertDoesNotExist()
    }
}
