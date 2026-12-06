package com.nekospeak.tts.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.*
import com.nekospeak.tts.engine.pocket.PocketTtsEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class CloneManagementUiTest {
    @get:Rule val ui=createComposeRule()
    @Test fun privatePhononCardSupportsCancelAndConfirmedDelete() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        require(c.packageName.endsWith(".handsetqa"))
        val p = PrefsManager(c)
        val previous = p.currentModel to p.currentVoice
        val label = "QA temporary " + java.util.UUID.randomUUID().toString().take(8)
        val source = File.createTempFile("qa-phonon-source-", ".safetensors", c.cacheDir)
        val id = try {
            val starter = PhononLibrary.starters.first()
            c.assets.open("gradium_voices/${starter.id}.safetensors").use { input -> source.outputStream().use { input.copyTo(it) } }
            PhononLibrary.addCustom(c, source, label, "en")
        } catch (e: Throwable) { source.delete(); throw e }
        try {
            p.selectModel(PhononLibrary.MULTI, id)
            ui.setContent { MainScreen() }
            val button = "Delete $label"
            ui.waitUntil(15000) { ui.onAllNodesWithTag("voice-catalog").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("voice-catalog").performScrollToNode(hasContentDescription(button))
            ui.onNodeWithContentDescription(button).performClick()
            ui.onNodeWithText("Cancel").performClick()
            assertEquals(label, PhononLibrary.customName(c, id))
            assertEquals(id, p.currentVoice)
            ui.onNodeWithContentDescription(button).performClick()
            ui.onNodeWithText("Delete").performClick()
            ui.waitUntil(10000) { PhononLibrary.customName(c, id) == null && p.currentVoice == SpeechModelDefaults.voice(PhononLibrary.MULTI) }
            assertTrue(source.isFile)
            ui.onNodeWithContentDescription(button).assertDoesNotExist()
        } finally {
            PhononLibrary.removeCustom(c, id)
            source.delete()
            p.selectModel(previous.first, previous.second)
        }
    }

    @Test fun cancelKeepsCloneConfirmDeletesAndReturnsToDefault() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext;require(ctx.packageName.endsWith(".handsetqa"))
        val p=PrefsManager(ctx); val enc=PocketTtsEngine(ctx,cloneOnly=true)
        val id=try { runBlocking { check(enc.initialize());requireNotNull(enc.cloneVoice(File(ctx.cacheDir,"synthetic-reference.wav").path,"Sample for UI test")) } } finally { enc.release() }
        try {
            p.completeOnboarding("pocket_v1",id);ui.setContent { MainScreen() }
            ui.waitUntil(15000) { ui.onAllNodesWithTag("create-custom-voice").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("create-custom-voice").assertTextContains("Create or import a voice").performClick()
            androidx.test.espresso.Espresso.pressBack()
            ui.onNodeWithTag("voice-catalog").performScrollToNode(hasText("Sample for UI test (Cloned)"))
            ui.onNodeWithContentDescription("Delete Sample for UI test (Cloned)").performClick();ui.onNodeWithText("Cancel").performClick();assertTrue(PocketCloneFiles.exists(ctx.filesDir,id));assertEquals(id,p.currentVoice)
            ui.onNodeWithContentDescription("Delete Sample for UI test (Cloned)").performClick();ui.onNodeWithText("Delete").performClick();
            ui.waitUntil(10000) { !PocketCloneFiles.exists(ctx.filesDir,id) && p.currentVoice=="alba" }
        } finally { PocketCloneFiles.delete(ctx.filesDir,id);p.selectModel(SpeechModelIdentity.PARADEE_ENGLISH_ID) }
    }
}
