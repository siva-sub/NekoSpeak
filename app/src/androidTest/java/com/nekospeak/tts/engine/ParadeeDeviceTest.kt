package com.nekospeak.tts.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.engine.paradee.ParadeeEngine
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.sqrt

/** Start from an empty model directory: config, graph and normal phonemizer assets come from the APK. */
@RunWith(AndroidJUnit4::class)
class ParadeeDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun missingBundleFailsWithoutFallback() = runBlocking {
        val dir = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "empty-paradee").toFile()
        val engine = ParadeeEngine(context, dir)
        try {
            assertTrue(runCatching { engine.initialize() }.exceptionOrNull() is java.io.FileNotFoundException)
            assertFalse(engine.isInitialized())
        } finally { engine.release(); dir.delete() }
    }

    @Test fun realGraphMatchesHostVectors() = runBlocking {
        val dir = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "paradee-from-apk").toFile()
        val engine = ParadeeEngine(context, dir, bundled = true)
        val cases = instrumentation.context.assets.open("engine_vectors/paradee/cases.json").bufferedReader().use { JSONArray(it.readText()) }
        try {
            assertTrue(engine.initialize())
            assertEquals(24000, engine.getSampleRate())
            assertTrue(runCatching { engine.encodeForTest(SynthesisRequest("Hello.", "invalid_voice", language = "de-de")) }.exceptionOrNull() is IllegalArgumentException)
            assertEquals(4, cases.length())
            for (i in 0 until cases.length()) {
                val c = cases.getJSONObject(i)
                val request = SynthesisRequest(c.getString("text"), c.getString("voice"), language = c.getString("language"))
                val input = engine.encodeForTest(request)
                val ids = c.getJSONArray("input_ids")
                assertArrayEquals(LongArray(ids.length()) { ids.getLong(it) }, input.ids)
                assertEquals(c.getInt("voice_index"), input.voice)
                assertEquals(c.getString("phonemes"), input.phones)
                var received = 0
                engine.synthesize(request, object : TtsAudioSink {
                    override fun isCancelled() = false
                    override fun getSampleRate() = 24000
                    override fun onAudioAvailable(samples: FloatArray): Boolean {
                        assertTrue(samples.all { it.isFinite() })
                        assertTrue(sqrt(samples.sumOf { it.toDouble() * it } / samples.size) >= 1e-5)
                        received += samples.size
                        return true
                    }
                })
                assertEquals(c.getInt("samples"), received)
            }
        } finally { engine.release(); dir.deleteRecursively() }
    }
}
