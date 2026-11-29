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
            ui.onNodeWithContentDescription("Delete Voice").performClick();ui.onNodeWithText("Cancel").performClick();assertTrue(PocketCloneFiles.exists(ctx.filesDir,id));assertEquals(id,p.currentVoice)
            ui.onNodeWithContentDescription("Delete Voice").performClick();ui.onNodeWithText("Delete").performClick();
            ui.waitUntil(10000) { !PocketCloneFiles.exists(ctx.filesDir,id) && p.currentVoice=="alba" }
        } finally { PocketCloneFiles.delete(ctx.filesDir,id);p.selectModel(SpeechModelIdentity.PARADEE_ENGLISH_ID) }
    }
}
