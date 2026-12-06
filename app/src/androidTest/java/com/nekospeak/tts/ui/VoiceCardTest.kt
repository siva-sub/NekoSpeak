package com.nekospeak.tts.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.DownloadState
import com.nekospeak.tts.ui.components.VoiceCard
import com.nekospeak.tts.ui.viewmodel.Voice
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class VoiceCardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun narrowPiperCardWrapsMetadataAndKeepsSeparateActions() {
        var selected = 0
        var downloaded = 0
        val voice =
            Voice(
                "test",
                "Amy — English high quality",
                "English",
                "Female",
                "United States",
                downloadState = DownloadState.NotDownloaded,
                modelType = "piper_test",
            )
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.5f)) {
                    Box(Modifier.width(320.dp)) {
                        VoiceCard(voice, true, { selected++ }, { downloaded++ })
                    }
                }
            }
        }
        compose.onNodeWithText(voice.name).assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("Piper · Female · English · United States", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("🔊", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Download Voice").assertIsDisplayed().performClick()
        assertEquals(1, downloaded)
        assertEquals("Download must not also select the card", 0, selected)
        compose.onNodeWithText(voice.name).performClick()
        assertEquals(1, selected)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.getExternalFilesDir(null), "voice-card-large-font.png").outputStream().use {
            compose
                .onRoot()
                .captureToImage()
                .asAndroidBitmap()
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun downloadProgressDoesNotOfferAnotherDownload() {
        compose.setContent {
            MaterialTheme {
                VoiceCard(
                    Voice("test", "Amy", "English", "Female", "US", DownloadState.Downloading, 0.5f, modelType = "piper_test"),
                    false,
                    {},
                    {},
                )
            }
        }
        compose.onNodeWithText("Downloading 50%", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Download Voice").assertDoesNotExist()
    }
}
