package com.nekospeak.tts.engine

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class TtsEngineV2ContractTest {

    @Test
    fun synthesisRequestDefaults() {
        val req = SynthesisRequest(text = "hello")
        assertEquals("hello", req.text)
        assertNull(req.voice)
        assertEquals(1.0f, req.speed, 0.001f)
        assertEquals("en-us", req.language)
        assertNull(req.locale)
        assertFalse(req.isCancelled())
    }

    @Test
    fun synthesisRequestAllFields() {
        val req = SynthesisRequest(
            text = "test",
            voice = "af_heart",
            speed = 1.5f,
            language = "es-es",
            locale = Locale("es", "ES"),
            isCancelled = { true }
        )
        assertEquals("test", req.text)
        assertEquals("af_heart", req.voice)
        assertEquals(1.5f, req.speed, 0.001f)
        assertEquals("es-es", req.language)
        assertEquals(Locale("es", "ES"), req.locale)
        assertTrue(req.isCancelled())
    }

    @Test
    fun synthesisRequestIsCancelledCallable() {
        var cancelled = false
        val req = SynthesisRequest(text = "hi", isCancelled = { cancelled })
        assertFalse(req.isCancelled())
        cancelled = true
        assertTrue(req.isCancelled())
    }

    @Test
    fun deprecatedGenerateDelegatesToSynthesize() = runBlocking {
        var synthesizeCalled = false
        var capturedText = ""
        var capturedSpeed = 0f
        var capturedVoice: String? = null
        var audioSent = false

        val engine = object : TtsEngine {
            override suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink) {
                synthesizeCalled = true
                capturedText = request.text
                capturedSpeed = request.speed
                capturedVoice = request.voice
                val proceed = sink.onAudioAvailable(floatArrayOf(0.1f, 0.2f))
                audioSent = proceed
            }

            override suspend fun initialize(): Boolean = true
            override fun getSampleRate(): Int = 24000
            override fun getVoices(): List<String> = emptyList()
            override fun release() {}
            override fun isInitialized(): Boolean = true
        }

        @Suppress("DEPRECATION")
        engine.generate("hello", 1.2f, "af_heart") { true }

        assertTrue("synthesize should be called", synthesizeCalled)
        assertEquals("hello", capturedText)
        assertEquals(1.2f, capturedSpeed, 0.001f)
        assertEquals("af_heart", capturedVoice)
        assertTrue("audio should be forwarded via adapter", audioSent)
    }

    @Test
    fun deprecatedGenerateStopPropagation() = runBlocking {
        var synthesizeCalled = false

        val engine = object : TtsEngine {
            override suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink) {
                synthesizeCalled = true
                sink.onAudioAvailable(floatArrayOf(0.1f))
            }

            override suspend fun initialize(): Boolean = true
            override fun getSampleRate(): Int = 24000
            override fun getVoices(): List<String> = emptyList()
            override fun release() {}
            override fun isInitialized(): Boolean = true
        }

        @Suppress("DEPRECATION")
        engine.generate("hello") { false }

        assertTrue("synthesize should still be called", synthesizeCalled)
    }

    @Test
    fun ttsAudioSinkContract() {
        val sink = object : TtsAudioSink {
            private var cancelled = false
            override fun onAudioAvailable(samples: FloatArray): Boolean {
                return !cancelled && samples.isNotEmpty()
            }
            override fun isCancelled(): Boolean = cancelled
            override fun getSampleRate(): Int = 22050
            fun cancel() { cancelled = true }
        }

        assertTrue(sink.onAudioAvailable(floatArrayOf(0.5f)))
        assertFalse(sink.isCancelled())
        assertEquals(22050, sink.getSampleRate())

        sink.cancel()
        assertFalse(sink.onAudioAvailable(floatArrayOf(0.5f)))
        assertTrue(sink.isCancelled())
    }

    @Test
    fun engineDefaultMethods() {
        val engine = object : TtsEngine {
            override suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink) {}
            override suspend fun initialize(): Boolean = true
            override fun getSampleRate(): Int = 24000
            override fun getVoices(): List<String> = emptyList()
            override fun release() {}
            override fun isInitialized(): Boolean = true
        }

        assertFalse("supportsVoiceCloning defaults false", engine.supportsVoiceCloning())
        assertEquals("getClonedVoices defaults empty", emptyList<String>(), engine.getClonedVoices())
        assertFalse("deleteClonedVoice defaults false", engine.deleteClonedVoice("x"))
    }
}
