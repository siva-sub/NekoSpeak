package com.nekospeak.tts.engine

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.ModelRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in live network check: -e modelDownloadIds kitten2_nano_en,kitten2_mini_en,... */
@RunWith(AndroidJUnit4::class)
class ModelDownloadDeviceTest {
    @Test fun requestedCatalogModelsInstallThroughTheProductionDownloader() =
        runBlocking {
            val ids = InstrumentationRegistry.getArguments().getString("modelDownloadIds")
            assumeTrue("Supply modelDownloadIds to permit live model downloads", !ids.isNullOrBlank())
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val failures = mutableListOf<String>()
            for (id in ids!!.split(',').map { it.trim() }) {
                var completed = false
                var success = false
                val start = System.nanoTime()
                ModelRepository.downloadModel(context, id) {
                    completed = true
                    success = it
                }
                val installed = ModelRepository.isInstalled(context, id)
                val error = ModelRepository.getDownloadError(id)
                Log.i(
                    "ModelDownloadDevice",
                    "id=$id completed=$completed success=$success installed=$installed elapsedMs=${(System.nanoTime() - start) / 1_000_000} error=$error",
                )
                if (!completed || !success || !installed) failures += "$id: $error"
            }
            assertTrue(failures.joinToString("\n"), failures.isEmpty())
        }
}
