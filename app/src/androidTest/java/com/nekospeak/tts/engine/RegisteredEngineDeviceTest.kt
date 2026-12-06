package com.nekospeak.tts.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.ModelRepository
import com.nekospeak.tts.data.SpeechModelDefaults
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Factory-level checks only; do not treat these as system TTS or app preview tests. */
@RunWith(AndroidJUnit4::class)
class RegisteredEngineDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val id = com.nekospeak.tts.data.SpeechModelIdentity.PARADEE_ENGLISH_ID

    /** Actual production preview speaker and Android framework speak (no direct engine calls). */
    @Test fun previewAndSystemRequests() {
        val ready = true // Public engine now provisions the verified APK assets
        val prefs = context.getSharedPreferences("nekospeak_prefs", 0)
        val before = prefs.getString("current_model", null)
        val init = java.util.concurrent.CountDownLatch(1)
        var initCode = -1
        val previewBytes = java.util.concurrent.atomic.AtomicInteger()
        val previewAudible = java.util.concurrent.atomic.AtomicBoolean()
        // Tee the real framework callback; the production preview listener still receives it.
        val client = object : android.speech.tts.TextToSpeech(context, { initCode = it; init.countDown() }, context.packageName) {
            override fun setOnUtteranceProgressListener(listener: android.speech.tts.UtteranceProgressListener): Int =
                super.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(id: String) = listener.onStart(id)
                    override fun onDone(id: String) = listener.onDone(id)
                    @Deprecated("legacy") override fun onError(id: String) = listener.onError(id)
                    override fun onError(id: String, code: Int) = listener.onError(id, code)
                    override fun onStop(id: String, interrupted: Boolean) = listener.onStop(id, interrupted)
                    override fun onAudioAvailable(id: String, data: ByteArray) {
                        if (id.startsWith("preview_")) { previewBytes.addAndGet(data.size); if (data.any { it != 0.toByte() }) previewAudible.set(true) }
                        listener.onAudioAvailable(id, data)
                    }
                })
        }
        try {
            assertTrue(init.await(30, java.util.concurrent.TimeUnit.SECONDS)); assertEquals(0, initCode)
            assertTrue(prefs.edit().putString("current_model", id).commit())
            for (text in listOf("The red kite.", "Stop now!")) {
                val finished = java.util.concurrent.CountDownLatch(1)
                var ok: Boolean? = null
                val queued = com.nekospeak.tts.audio.NekoTtsPreviewSpeaker.speak(context, com.nekospeak.tts.data.PrefsManager(context), client, text, "af_heart") { result -> ok = result; finished.countDown() }
                assertEquals(0, queued); assertTrue("preview $text", finished.await(30, java.util.concurrent.TimeUnit.SECONDS)); assertEquals(ready, ok)
                assertEquals(if (!ready) 0 else if (text.startsWith("The")) 72000 else 68400, previewBytes.get())
                assertEquals(ready, previewAudible.get())
                android.util.Log.i("ParadeeEndpoints", "preview: $text success=$ok bytes=${previewBytes.getAndSet(0)} nonSilent=${previewAudible.getAndSet(false)}")
                val done = java.util.concurrent.CountDownLatch(1)
                val bytes = java.util.concurrent.atomic.AtomicInteger(); val audible = java.util.concurrent.atomic.AtomicBoolean()
                var code = 999
                val token = "system-${text.substringBefore(' ')}"
                client.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(id: String) {}
                    override fun onAudioAvailable(id: String, data: ByteArray) { if (id == token) { bytes.addAndGet(data.size); if (data.any { it != 0.toByte() }) audible.set(true) } }
                    override fun onDone(id: String) { if (id == token) { code = 0; done.countDown() } }
                    @Deprecated("legacy") override fun onError(id: String) = onError(id, -1)
                    override fun onError(id: String, error: Int) { if (id == token) { code = error; done.countDown() } }
                })
                val args = android.os.Bundle().apply { putString("${context.packageName}.previewVoice", "af_heart"); putString(android.speech.tts.TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, token) }
                assertEquals(0, client.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, args, token))
                assertTrue("system $text", done.await(30, java.util.concurrent.TimeUnit.SECONDS)); assertEquals(if (ready) 0 else -9, code)
                assertEquals(ready, audible.get()); assertEquals(if (!ready) 0 else if (text.startsWith("The")) 72000 else 68400, bytes.get())
                android.util.Log.i("ParadeeEndpoints", "$token: $text code=$code bytes=${bytes.get()} nonSilent=${audible.get()}")
            }
        } finally { client.shutdown(); prefs.edit().putString("current_model", before).commit() }
    }

    @Test fun publicRegistrationMatchesModel() {
        assertTrue(ModelRepository.speechModels.any { it.id == id })
        assertEquals("ParadeeEngine", EngineFactory.createEngine(context, id).also { it.release() }.javaClass.simpleName)
        assertTrue(SpeechModelDefaults.acceptsVoice(id, "ff_siwis"))
    }

    @Test fun missingLocalBundleCannotInitialize() = runBlocking {
        val empty = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "missing-local-model").toFile()
        val isolated = object : android.content.ContextWrapper(context) {
            override fun getFilesDir() = empty
        }
        val engine = com.nekospeak.tts.engine.paradee.ParadeeEngine(isolated, empty)
        try {
            assertTrue(runCatching { engine.initialize() }.exceptionOrNull() is java.io.FileNotFoundException)
            assertFalse(engine.isInitialized())
        } finally { engine.release(); empty.delete() }
    }

    /** Requires the legally staged fixed bundle inside files/experimental/paradee. */
    @Test fun paradeeLocalFactory() = runBlocking {
        val engine = localParadeeForTest(context, id)
        try {
            assertTrue(engine.initialize())
            assertEquals(listOf("af_heart", "bf_isabella", "am_puck", "bm_fable", "hf_alpha", "hm_omega", "ff_siwis", "em_alex"), engine.getVoices())
            for ((text, count) in listOf("The red kite." to 36000, "Stop now!" to 34200)) {
                var samples = 0
                val sink = object : TtsAudioSink {
                    override fun isCancelled() = false
                    override fun getSampleRate() = 24000
                    override fun onAudioAvailable(chunk: FloatArray): Boolean {
                        assertTrue(chunk.all(Float::isFinite) && chunk.any { kotlin.math.abs(it) > 1e-5f })
                        samples += chunk.size
                        return true
                    }
                }
                engine.synthesize(SynthesisRequest(text, "af_heart", language = "en-us"), sink)
                assertEquals(count, samples)
                assertTrue(runCatching { engine.synthesize(SynthesisRequest("Bonjour.", "not_a_voice", language = "fr-fr"), sink) }.exceptionOrNull() is IllegalArgumentException)
                assertEquals(count, samples)
            }
        } finally { engine.release() }
    }
}
