package com.nekospeak.tts.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.PrefsManager
import com.nekospeak.tts.ui.viewmodel.VoicesViewModel
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class CloneFailureContractTest {
    @Test fun lostDraftAndInvalidImportAreActionableWithoutChangingSpeechSelection() {
        val test = InstrumentationRegistry.getInstrumentation()
        val context = test.targetContext.applicationContext as Application
        val store = ViewModelStore()
        lateinit var vm: VoicesViewModel
        test.runOnMainSync {
            vm = ViewModelProvider.create(store, ViewModelProvider.AndroidViewModelFactory.getInstance(context)).get(VoicesViewModel::class)
        }
        val prefs = PrefsManager(context)
        val saved = prefs.currentModel to prefs.currentVoice
        val invalid = File.createTempFile("clone-invalid", ".wav", context.cacheDir)
        try {
            invalid.writeText("not a WAV file")
            vm.cloneVoice(UUID.randomUUID().toString(), "Missing")
            fun awaitError() = runBlocking { withTimeout(15000) { vm.uiState.first { it.cloneErrorMessage != null }.cloneErrorMessage!! } }
            assertTrue(awaitError().contains("sample", ignoreCase = true))
            vm.clearCloneError()
            vm.importClone(Uri.fromFile(invalid), "Invalid")
            assertTrue(awaitError().contains("WAV", ignoreCase = true))
            assertEquals(saved, prefs.currentModel to prefs.currentVoice)
        } finally {
            invalid.delete()
            test.runOnMainSync { store.clear() }
        }
    }
}
