package com.nekospeak.tts.engine

import android.content.ContextWrapper
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.PhononImport
import com.nekospeak.tts.data.ModelRepository
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PhononImportDeviceTest {
    @Test fun allFourDigestsRequiredBeforePublishingAnInstall() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val temp = java.nio.file.Files.createTempDirectory(ctx.cacheDir.toPath(), "verify-phonon-").toFile()
        val isolated = object : ContextWrapper(ctx) { override fun getFilesDir() = temp }
        val inputs = PhononImport.files.keys.map { Uri.fromFile(File(ctx.filesDir,"phonon40/$it")) }
        try {
            assertFalse(ModelRepository.isInstalled(isolated,PhononImport.ID))
            assertTrue(runCatching { PhononImport.install(isolated,List(4) { inputs[0] }) }.isFailure)
            assertFalse(File(temp,"phonon40").exists())
            val cancelled = runCatching { PhononImport.install(isolated,inputs) { throw kotlinx.coroutines.CancellationException() } }
            assertTrue(cancelled.exceptionOrNull() is kotlinx.coroutines.CancellationException)
            assertTrue(temp.listFiles().orEmpty().isEmpty())
            PhononImport.install(isolated,inputs.reversed())
            assertTrue(ModelRepository.isInstalled(isolated,PhononImport.ID))
        } finally { temp.deleteRecursively() }
    }
}
