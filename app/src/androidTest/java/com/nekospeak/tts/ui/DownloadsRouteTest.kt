package com.nekospeak.tts.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.nekospeak.tts.data.*
import com.nekospeak.tts.ui.screens.DownloadsRoute
import com.nekospeak.tts.ui.screens.downloads.DownloadInventory
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DownloadsRouteTest {
    @get:Rule val ui = createComposeRule()

    private class Inventory : DownloadInventory {
        override val engines = listOf(ModelInfo("one", "First engine", "Test model", emptyList()))
        override val components = emptyList<ModelInfo>()
        override fun downloadedVoices() = emptyList<VoiceInfo>()
        var ready = false
        var starts = 0
        var removes = 0
        var cancelled = 0
        lateinit var finish: CompletableDeferred<String?>
        override fun lastError(id: String): String? = null
        override fun installed(id: String) = ready
        override fun removeVoice(id: String) = error("Not a voice operation")
        override fun removeModel(id: String) { removes++; ready = false }
        override suspend fun download(id: String, progress: (ModelFileProgress) -> Unit): String? {
            starts++
            finish = CompletableDeferred()
            progress(ModelFileProgress("weights", 1, 2, 1, 10L, null))
            try { return finish.await().also { ready = it == null } }
            finally { if (!finish.isCompleted) cancelled++ }
        }
    }

    @Test fun searchDoesNotStopTransferAndRemoveRequiresConfirmation() {
        val inventory = Inventory()
        ui.setContent { DownloadsRoute(inventory, onBack = { error("Unexpected navigation") }) }
        ui.onNodeWithText("Download").performScrollTo().performClick()
        ui.onNodeWithText("File 1 of 2: weights").assertExists()
        ui.onNodeWithText("Search downloads").performTextInput("zzz")
        ui.onNodeWithText("File 1 of 2: weights").assertDoesNotExist()
        ui.onNodeWithText("Clear").performClick()
        ui.onNodeWithText("File 1 of 2: weights").assertExists()
        ui.runOnIdle { assertEquals(1, inventory.starts); inventory.finish.complete("Offline") }
        ui.onNodeWithText("Retry").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(2, inventory.starts); inventory.finish.complete(null) }
        ui.onNodeWithText("Ready offline").assertExists()
        ui.onNodeWithContentDescription("Remove First engine").performClick()
        ui.onNodeWithText("Keep").performClick()
        ui.runOnIdle { assertEquals(0, inventory.removes) }
        ui.onNodeWithContentDescription("Remove First engine").performClick()
        ui.onNodeWithText("Remove").performClick()
        ui.runOnIdle { assertFalse(inventory.ready); assertEquals(1, inventory.removes) }
    }

    @Test fun leavingRequiresConfirmationAndCancelsTheTransfer() {
        val inventory = Inventory()
        var exits = 0
        ui.setContent { DownloadsRoute(inventory, onBack = { exits++ }) }
        ui.onNodeWithText("Download").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Keep downloading").performClick()
        ui.runOnIdle { assertEquals(0, exits); assertEquals(0, inventory.cancelled) }
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Stop and leave").performClick()
        ui.runOnIdle { assertEquals(1, exits); assertEquals(1, inventory.cancelled) }
    }
}
