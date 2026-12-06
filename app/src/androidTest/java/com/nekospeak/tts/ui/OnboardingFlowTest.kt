package com.nekospeak.tts.ui

import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.compose.*
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.PrefsManager
import com.nekospeak.tts.ui.navigation.Screen
import com.nekospeak.tts.ui.screens.OnboardingScreen
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class OnboardingFlowTest {
    @get:Rule val compose = createComposeRule()
    private val preferences get() = PrefsManager(InstrumentationRegistry.getInstrumentation().targetContext)
    private var wasComplete = false

    @org.junit.Before fun startAtFirstRun() {
        wasComplete = preferences.isOnboardingComplete
        preferences.isOnboardingComplete = false
    }

    @org.junit.After fun restoreCompletion() { preferences.isOnboardingComplete = wasComplete }

    @Test
    fun staleDownloadDoesNotAdvanceEvenAfterReselectingTheOriginalModel() {
        val completed = kotlinx.coroutines.CompletableDeferred<Unit>()
        var installed = false
        var attempts = 0
        val transfers =
            object : com.nekospeak.tts.ui.screens.onboarding.StarterDownloads {
                override fun installed(context: android.content.Context, id: String) =
                    installed || id.startsWith("piper_")

                override suspend fun transfer(
                    context: android.content.Context,
                    id: String,
                    progress: (com.nekospeak.tts.data.ModelFileProgress) -> Unit,
                ): String? {
                    if (++attempts == 1) return "Test transfer interrupted"
                    completed.await()
                    installed = true
                    return null
                }
            }
        compose.setContent { OnboardingScreen(rememberNavController(), transfers) }
        compose.onNodeWithText("Other models for this language").performClick()
        compose.onNodeWithText("Kokoro v1.0").performScrollTo().performClick()
        compose.onNodeWithText("Download & continue").performClick()
        compose.onNodeWithText("Test transfer interrupted").assertIsDisplayed()
        compose.onNodeWithText("Retry download").performClick()
        compose.onNodeWithText("Piper · Amy (US English)").performScrollTo().performClick()
        compose.onNodeWithText("Kokoro v1.0").performScrollTo().performClick()
        compose.runOnIdle { completed.complete(Unit) }
        compose.onNodeWithText("What language do you read?").assertIsDisplayed()
        compose.onNodeWithText("Continue").performClick()
        compose.onNodeWithText("Choose your voice").assertIsDisplayed()
    }

    @Test
    fun tamilPickerOnlyOffersTamilAndPersistsTheSpeakerOnFinish() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = PrefsManager(context)
        val before = Triple(prefs.currentModel, prefs.currentVoice, prefs.isOnboardingComplete)
        val local =
            object : com.nekospeak.tts.ui.screens.onboarding.StarterDownloads {
                override fun installed(context: android.content.Context, id: String) = true

                override suspend fun transfer(
                    context: android.content.Context,
                    id: String,
                    progress: (com.nekospeak.tts.data.ModelFileProgress) -> Unit,
                ): String? = error("Already installed")
            }
        try {
            compose.setContent {
                val nav = rememberNavController()
                NavHost(nav, startDestination = Screen.Onboarding.route) {
                    composable(Screen.Onboarding.route) { OnboardingScreen(nav, local) }
                    composable(Screen.Voices.route) { Text("Setup saved") }
                }
            }
            compose.onNodeWithText("Reading language:", substring = true).performClick()
            compose.onNodeWithText("Find a language").performTextInput("Tamil")
            compose.onNodeWithText("தமிழ்", substring = true).performClick()
            compose.onNodeWithText("Indic Tiny · Tamil").assertExists()
            compose.onNodeWithText("Piper · Amy (US English)").assertDoesNotExist()
            compose.onNodeWithText("Continue").performClick()
            compose.onNodeWithText("Male", ignoreCase = true).performClick()
            compose.onNodeWithText("Continue").performClick()
            compose.onNodeWithText("Finish setup").performClick()
            compose.onNodeWithText("Setup saved").assertExists()
            assertEquals("indic_tiny_ta", prefs.currentModel)
            assertEquals("indic:ta:male", prefs.currentVoice)
        } finally {
            prefs.completeOnboarding(before.first, before.second)
            prefs.isOnboardingComplete = before.third
        }
    }

    @Test
    fun offlineSetupChangesSpeechSelectionOnlyOnFinish() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = PrefsManager(context)
        val original = Triple(prefs.currentModel, prefs.currentVoice, prefs.isOnboardingComplete)
        try {
            prefs.currentModel = "kokoro_v1.0"
            prefs.currentVoice = "af_heart"
            prefs.isOnboardingComplete = false
            val restore = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
            restore.setContent {
                val nav = rememberNavController()
                NavHost(nav, startDestination = Screen.Onboarding.route) {
                    composable(Screen.Onboarding.route) {
                        OnboardingScreen(nav, openAndroidSettings = { false })
                    }
                    composable(Screen.Voices.route) { Text("Voice list reached") }
                }
            }
            compose.onNodeWithText("Piper · Amy (US English)").performScrollTo().performClick()
            compose.onNodeWithText("Continue").performClick()
            restore.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("Amy (Low)").assertIsDisplayed()
            compose.onNodeWithText("Continue").performClick()
            compose
                .onNodeWithText("Reading with the screen off")
                .performScrollTo()
                .assertIsDisplayed()
            compose.onNodeWithText("Finish setup").assertIsEnabled()
            assertEquals("kokoro_v1.0", prefs.currentModel)
            assertFalse(prefs.isOnboardingComplete)
            compose.onNodeWithText("Finish setup").performClick()
            compose.onNodeWithText("Voice list reached").assertExists()
            assertEquals("piper_en_US-amy-low", prefs.currentModel)
            assertEquals("en_US-amy-low", prefs.currentVoice)
            assertTrue(prefs.isOnboardingComplete)
        } finally {
            prefs.currentModel = original.first
            prefs.currentVoice = original.second
            prefs.isOnboardingComplete = original.third
        }
    }
}
