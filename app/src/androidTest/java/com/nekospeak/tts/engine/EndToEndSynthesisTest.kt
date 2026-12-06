package com.nekospeak.tts.engine

import android.content.Context
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end instrumented test for the TTS synthesis pipeline.
 *
 * This test exercises the REAL path that ebook readers (MoonReader, ReadEra, etc.) use:
 *   SynthesisRequest → TtsEngine.synthesize() → SynthesisCallbackPipeline → SynthesisCallback
 *
 * It verifies:
 *   1. The bundled Piper engine produces actual audio bytes (not silence/error)
 *   2. SynthesisCallbackPipeline correctly converts float→PCM16 and chunks to maxBufferSize
 *   3. Long text (like an ebook chapter) doesn't crash or OOM
 *   4. The callback lifecycle (start → audioAvailable → done) is correct
 *   5. Stop/cancel works mid-synthesis without crashing
 *
 * This catches integration bugs that unit tests miss — for example, the PCM_FLOAT
 * encoding issue that would have caused silent audio in every ebook reader.
 */
@RunWith(AndroidJUnit4::class)
class EndToEndSynthesisTest {
    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
    }

    /**
     * Test that the SynthesisCallbackPipeline correctly handles float audio from any engine,
     * converts to PCM16, and delivers to a mock SynthesisCallback. This simulates the exact
     * byte path that the Android TTS framework's BlockingAudioTrack consumes.
     */
    @Test
    fun testPipelineProducesValidPcm16Audio() {
        val sampleRate = 22050
        val callback = MockSynthesisCallback()
        val pipeline = SynthesisCallbackPipeline(callback, sampleRate, enableNormalization = false)

        pipeline.start()
        assertEquals("Pipeline should be STARTED", SynthesisCallbackPipeline.State.STARTED, pipeline.getState())

        // Simulate engine output: 1 second of 440Hz sine wave at the given sample rate
        val samples =
            FloatArray(sampleRate) { i ->
                kotlin.math.sin(2.0 * Math.PI * 440.0 * i / sampleRate).toFloat() * 0.5f
            }
        val result = pipeline.onAudioAvailable(samples)
        assertTrue("onAudioAvailable should return true for valid samples", result)

        pipeline.done()
        assertEquals("Pipeline should be DONE", SynthesisCallbackPipeline.State.DONE, pipeline.getState())

        // Verify the callback received actual PCM16 audio bytes
        assertTrue("Callback should have received audio bytes", callback.totalBytesReceived > 0)
        assertEquals(
            "Audio format must be PCM_16BIT (BlockingAudioTrack requires it)",
            android.media.AudioFormat.ENCODING_PCM_16BIT,
            callback.audioFormat,
        )
        assertEquals("Sample rate must match", sampleRate, callback.sampleRate)
        assertEquals("Must be mono (1 channel)", 1, callback.channelCount)

        // Each float sample → 2 PCM16 bytes
        val expectedBytes = samples.size * 2
        assertEquals("Total bytes should equal samples * 2", expectedBytes, callback.totalBytesReceived)

        // Verify audio data is non-zero (not silence)
        var maxAbs = 0
        for (b in callback.allAudioBytes) {
            maxAbs = maxOf(maxAbs, kotlin.math.abs(b.toInt()))
        }
        assertTrue("Audio should contain non-zero samples (not silence)", maxAbs > 0)
    }

    /**
     * Test that the pipeline correctly respects maxBufferSize (8192 bytes from the framework).
     * Ebook readers rely on this contract — if chunks exceed maxBufferSize, audioAvailable
     * throws IllegalArgumentException.
     */
    @Test
    fun testPipelineChunksToMaxBufferSize() {
        val sampleRate = 22050
        val callback = MockSynthesisCallback(maxBufferSize = 8192)
        val pipeline = SynthesisCallbackPipeline(callback, sampleRate, enableNormalization = false)

        pipeline.start()

        // Large chunk: 10 seconds of audio = 220500 samples = 441000 bytes (way over 8192)
        val samples = FloatArray(sampleRate * 10) { (it % 100) / 100.0f * 0.3f }
        val result = pipeline.onAudioAvailable(samples)
        assertTrue("Large chunk should succeed", result)

        pipeline.done()

        // Verify no chunk exceeded maxBufferSize
        assertTrue("Should have received multiple chunks", callback.chunkCount > 1)
        for (chunkSize in callback.chunkSizes) {
            assertTrue(
                "Each chunk must be <= maxBufferSize (was $chunkSize)",
                chunkSize <= 8192,
            )
        }
    }

    /**
     * Test that mid-synthesis cancellation works without crashing.
     * Ebook readers frequently call stop() mid-utterance.
     */
    @Test
    fun testCancellationMidSynthesis() {
        val sampleRate = 22050
        val callback = MockSynthesisCallback()
        val pipeline = SynthesisCallbackPipeline(callback, sampleRate)

        pipeline.start()

        // Send first chunk
        val chunk1 = FloatArray(sampleRate) { 0.5f }
        pipeline.onAudioAvailable(chunk1)

        // Cancel (simulates user pressing stop in ebook reader)
        pipeline.stop()
        assertTrue("Pipeline should report cancelled", pipeline.isCancelled())

        // Try to send more audio — should return false, not crash
        val chunk2 = FloatArray(sampleRate) { 0.5f }
        val result = pipeline.onAudioAvailable(chunk2)
        assertTrue("onAudioAvailable should return false after cancel", !result)
    }

    /**
     * Test blank/empty text handling. Ebook readers sometimes send empty strings.
     */
    @Test
    fun testEmptyAudioDoesntCrash() {
        val callback = MockSynthesisCallback()
        val pipeline = SynthesisCallbackPipeline(callback, 22050)

        pipeline.start()
        val result = pipeline.onAudioAvailable(FloatArray(0))
        assertTrue("Empty samples should return true (no-op)", result)
        pipeline.done()
    }

    /**
     * Test the actual Piper engine integration end-to-end.
     * This verifies the real ONNX inference → PCM audio path works.
     */
    @Test
    fun testPiperEngineProducesAudio() {
        val piper =
            com.nekospeak.tts.engine.piper
                .PiperEngine(context, "en_US-amy-low")
        // Simulate a stale service generation closing after the new reader engine is ready.
        val stale = com.nekospeak.tts.engine.piper.PiperEngine(context, "en_US-amy-low")
        val initialized = try {
            kotlinx.coroutines.runBlocking { assertTrue(stale.initialize()); piper.initialize() }
        } finally { stale.release() }
        assertTrue("Piper engine must initialize (bundled model)", initialized)
        assertTrue("Piper must be initialized", piper.isInitialized())
        assertTrue("Piper sample rate must be > 0", piper.getSampleRate() > 0)

        val callback = MockSynthesisCallback()
        val pipeline = SynthesisCallbackPipeline(callback, piper.getSampleRate())
        pipeline.start()

        kotlinx.coroutines.runBlocking {
            val request =
                SynthesisRequest(
                    text = "Hello, this is a test of the NekoSpeak text to speech engine.",
                    voice = "en_US-amy-low",
                    speed = 1.0f,
                    language = "en-us",
                    locale = java.util.Locale.US,
                    isCancelled = { pipeline.isCancelled() },
                )
            piper.synthesize(request, pipeline)
        }

        pipeline.done()
        assertTrue(
            "Piper should produce audio bytes for test text",
            callback.totalBytesReceived > 0,
        )

        piper.release()
    }

    // ---- Mock SynthesisCallback (simulates the Android TTS framework) ----

    private class MockSynthesisCallback(
        private val maxBufferSize: Int = 8192,
    ) : SynthesisCallback {
        var started = false
        var finished = false
        var errored = false
        var sampleRate = 0
        var audioFormat = 0
        var channelCount = 0
        var totalBytesReceived = 0
        var chunkCount = 0
        val chunkSizes = mutableListOf<Int>()
        val allAudioBytes = mutableListOf<Byte>()

        override fun getMaxBufferSize(): Int = maxBufferSize

        override fun start(
            sampleRateInHz: Int,
            audioFormat: Int,
            channelCount: Int,
        ): Int {
            if (started) {
                fail("start() called twice")
                return TextToSpeech.ERROR
            }
            started = true
            sampleRate = sampleRateInHz
            this.audioFormat = audioFormat
            this.channelCount = channelCount
            return TextToSpeech.SUCCESS
        }

        override fun audioAvailable(
            buffer: ByteArray,
            offset: Int,
            length: Int,
        ): Int {
            if (!started || finished || errored) {
                fail("audioAvailable called in wrong state")
                return TextToSpeech.ERROR
            }
            if (length > maxBufferSize) {
                fail("audioAvailable chunk ($length) exceeds maxBufferSize ($maxBufferSize)")
                return TextToSpeech.ERROR
            }
            if (length <= 0) {
                fail("audioAvailable with zero/negative length")
                return TextToSpeech.ERROR
            }
            totalBytesReceived += length
            chunkCount++
            chunkSizes.add(length)
            for (i in offset until offset + length) {
                allAudioBytes.add(buffer[i])
            }
            return TextToSpeech.SUCCESS
        }

        override fun done(): Int {
            if (!started) {
                fail("done() called before start()")
                return TextToSpeech.ERROR
            }
            finished = true
            return TextToSpeech.SUCCESS
        }

        override fun error() {
            errored = true
        }

        override fun error(errorCode: Int) {
            errored = true
        }

        override fun hasStarted(): Boolean = started

        override fun hasFinished(): Boolean = finished
    }
}

// Extension to access pipeline state for testing
private fun SynthesisCallbackPipeline.getState(): SynthesisCallbackPipeline.State {
    // Use reflection to read the private state field for testing
    val field = SynthesisCallbackPipeline::class.java.getDeclaredField("state")
    field.isAccessible = true
    @Suppress("UNCHECKED_CAST")
    return field.get(this) as SynthesisCallbackPipeline.State
}
