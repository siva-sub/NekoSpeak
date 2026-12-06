package com.nekospeak.tts.engine

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Bind the actual package as a reader would, without changing the Android default engine. */
class FrameworkReaderTest {
    @Test fun namedEngineSynthesizesBundledPiperToNonSilentWave() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = InstrumentationRegistry.getArguments().getString("readerEngine") ?: context.packageName
        assertEquals(16000, readerWaveSampleRate(engine, "piper_en_US-amy-low"))
    }

    @Test fun namedEngineSynthesizesBundledParadee() {
        val engine = InstrumentationRegistry.getArguments().getString("readerEngine") ?: InstrumentationRegistry.getInstrumentation().targetContext.packageName
        assertEquals(24000, readerWaveSampleRate(engine,"paradee_v1.3_en", "The red kite."))
    }
}

internal fun readerWaveSampleRate(engine: String, modelId: String?, text: String = "A red kite in the sky.", timeoutSeconds: Long = 60, voice: String? = null, saveWave: File? = null, frameworkVoice: String? = null, expectedLanguage: String? = null, expectedError: Int? = null): Int {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context = instrumentation.targetContext
    val latch = CountDownLatch(1)
    val status = AtomicInteger(-999)
    val client = TextToSpeech(context, { status.set(it); latch.countDown() }, engine)
    val file = File.createTempFile("reader-", ".wav", context.cacheDir)
    try {
        assertTrue("Initialize $engine", latch.await(30, TimeUnit.SECONDS))
        assertEquals(TextToSpeech.SUCCESS, status.get())
        assertTrue("Named engine installed", client.engines.any { it.name == engine })
        if (frameworkVoice != null && expectedLanguage != null) {
            val locale = java.util.Locale.forLanguageTag(expectedLanguage)
            assertTrue("Reader supports $expectedLanguage", client.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE)
            val selected = client.voices.single { it.name == frameworkVoice }
            assertEquals(locale.language, selected.locale.language)
            assertEquals(TextToSpeech.SUCCESS, client.setVoice(selected))
            assertEquals(frameworkVoice, client.voice.name)
        }
        val token = "reader-piper-${System.nanoTime()}"
        val done = CountDownLatch(1)
        val terminal = AtomicInteger(-999)
        client.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = Unit
            override fun onDone(id: String) { if (id == token) { terminal.set(0); done.countDown() } }
            @Deprecated("legacy") override fun onError(id: String) = onError(id, -1)
            override fun onError(id: String, code: Int) { if (id == token) { terminal.set(code); done.countDown() } }
        })
        val args = Bundle().apply { if (modelId != null) putString("$engine.modelId", modelId); if (voice != null) putString("$engine.previewVoice", voice) }
        assertEquals(0, client.synthesizeToFile(text, args, file, token))
        assertTrue("Reader terminal callback", done.await(timeoutSeconds, TimeUnit.SECONDS))
        if (expectedError != null) {
            assertEquals("Requested preview must fail instead of substituting a voice", expectedError, terminal.get())
            return 0
        }
        assertEquals(0, terminal.get())
        val wav = file.readBytes()
        assertTrue("Nonempty PCM", wav.size > 1000)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertTrue("Not a silent callback", wav.asSequence().drop(44).any { it != 0.toByte() })
        saveWave?.writeBytes(wav)
        return java.nio.ByteBuffer.wrap(wav, 24, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int
    } finally { client.shutdown(); file.delete() }
}
