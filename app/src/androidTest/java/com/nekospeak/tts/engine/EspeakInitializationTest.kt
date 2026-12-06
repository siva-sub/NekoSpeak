package com.nekospeak.tts.engine

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nekospeak.tts.utils.AssetUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EspeakInitializationTest {
    private fun missingDir(context: Context): File = File(context.cacheDir, "espeak-missing-${System.nanoTime()}").apply { mkdirs() }

    /**
     * Public contract on a COLD native layer: missing data must fail initialization
     * (`-1`, not ready), then valid data must succeed on retry. The bundled eSpeak
     * returns sample rate 0 on missing data; a `res >= 0` check once logged that as
     * "initialized successfully".
     *
     * Skipped (visibly, via Assume) only when another test already initialized eSpeak
     * in this process: native then returns a stale sample rate and the cold contract
     * cannot be observed here. EspeakWrapperInitContractTest pins the classification
     * deterministically.
     */
    @Test
    fun coldMissingDataFailsThenValidDataRetrySucceeds() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AssetUtils.extractAssets(context, "espeak-ng-data", context.filesDir)
        val missing = missingDir(context)
        val wrapper = EspeakWrapper()
        assumeFalse("eSpeak already initialized in this process", EspeakWrapper.isReady())
        try {
            assertEquals("missing data must classify as failure", -1, wrapper.initializeSafe(missing.absolutePath))
            assertFalse("missing data must not mark eSpeak ready", EspeakWrapper.isReady())
            assertEquals(-1, EspeakWrapper.lastInitResult())
            assertTrue(
                "valid bundled data must initialize after failure",
                wrapper.initializeSafe(context.filesDir.absolutePath) > 0,
            )
            assertTrue(EspeakWrapper.isReady())
        } finally {
            missing.delete()
        }
    }

    /**
     * Exercise the JNI boundary even if another test has warmed the process-wide wrapper.
     * Calling initializeSafe() alone could hit its cache and never exercise missing data.
     * Before DONT_EXIT, this call terminates the instrumentation process via exit(1).
     */
    @Test
    fun missingDataDoesNotTerminateProcessAndValidDataCanInitialize() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AssetUtils.extractAssets(context, "espeak-ng-data", context.filesDir)
        val missing = missingDir(context)
        val wrapper = EspeakWrapper()
        val nativeInitialize =
            EspeakWrapper::class.java
                .getDeclaredMethod("initialize", String::class.java)
                .apply { isAccessible = true }
        val globalLock =
            EspeakWrapper::class.java
                .getDeclaredField("globalLock")
                .apply { isAccessible = true }
                .get(null)

        try {
            synchronized(globalLock) {
                try {
                    val result = nativeInitialize.invoke(wrapper, missing.absolutePath) as Int
                    Log.i("EspeakInitialization", "missing-data JNI returned $result; process survived")
                    // The legacy API can return its previous sample rate on error. This
                    // assertion's contract is survival, not that a warm return code is valid.
                } finally {
                    val sampleRate = nativeInitialize.invoke(wrapper, context.filesDir.absolutePath) as Int
                    assertTrue("Valid bundled data must initialize after failure", sampleRate > 0)
                }
            }
            assertTrue(wrapper.initializeSafe(context.filesDir.absolutePath) > 0)
            assertTrue(EspeakWrapper.isReady())
            assertTrue(wrapper.textToPhonemesSafe("hello", "en-us").isNotBlank())
        } finally {
            missing.delete()
        }
    }
}
