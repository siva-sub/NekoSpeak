package com.nekospeak.tts.engine

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.engine.matcha.MatchaTtsEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** Opt-in real-weights tests. See tools/models/README.md for verified staging. */
@RunWith(AndroidJUnit4::class)
class MatchaDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = File(context.getExternalFilesDir(null), "experimental/matcha_litert")

    @Test fun producesRepeatablePcmAndHonorsCancellationAndBackpressure() =
        runBlocking {
            assumeTrue("Stage the pinned Matcha bundle before running this test", File(directory, "matcha_vocoder_fp16.tflite").isFile)
            val engine = MatchaTtsEngine(directory, seed = 42L)
            try {
                val started = System.nanoTime()
                assertTrue("Matcha initialization failed; inspect logcat", engine.initialize())
                val loaded = System.nanoTime()
                val audio = ArrayList<FloatArray>()

                fun sink(accept: Boolean = true) =
                    object : TtsAudioSink {
                        override fun getSampleRate() = 22050

                        override fun isCancelled() = false

                        override fun onAudioAvailable(samples: FloatArray): Boolean {
                            audio.add(samples)
                            return accept
                        }
                    }
                val request = SynthesisRequest("Hello world. This is a speech test.", language = "en-us")
                engine.synthesize(request, sink())
                val first = audio.flatMap { it.asIterable() }.toFloatArray()
                assertTrue(first.size > 2205)
                assertTrue(first.all { it.isFinite() && it in -1f..1f })
                val rms = sqrt(first.sumOf { it.toDouble() * it } / first.size)
                assertTrue("Silent output: rms=$rms", rms > 0.001)
                val finished = System.nanoTime()
                val wav = File(context.getExternalFilesDir(null), "matcha-device.wav")
                writeWav(wav, first)
                Log.i(
                    "MatchaDeviceTest",
                    "loadMs=${(loaded - started) / 1e6} synthMs=${(finished - loaded) / 1e6} samples=${first.size} rms=$rms wav=$wav",
                )
                audio.clear()
                engine.synthesize(request, sink())
                assertArrayEquals(first, audio.flatMap { it.asIterable() }.toFloatArray(), 0.00001f)
                audio.clear()
                try {
                    engine.synthesize(request.copy(isCancelled = { true }), sink())
                    fail("Expected cancellation")
                } catch (_: CancellationException) {
                    // caller-owned cancellation is preserved
                }
                assertTrue(audio.isEmpty())
                try {
                    engine.synthesize(request.copy(text = "Hello world. ".repeat(40)), sink(accept = false))
                    fail("Expected sink stop")
                } catch (_: CancellationException) {
                    // no next chunk after sink rejection
                }
                assertEquals(1, audio.size)
                engine.release()
                assertFalse(engine.isInitialized())
                assertTrue("Engine must initialize again after release", engine.initialize())
            } finally {
                engine.release()
            }
        }

    private fun writeWav(
        file: File,
        audio: FloatArray,
    ) {
        val bytes = ByteBuffer.allocate(44 + audio.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()).putInt(36 + audio.size * 2).put("WAVEfmt ".toByteArray())
        bytes
            .putInt(16)
            .putShort(1)
            .putShort(1)
            .putInt(22050)
            .putInt(44100)
            .putShort(2)
            .putShort(16)
        bytes.put("data".toByteArray()).putInt(audio.size * 2)
        audio.forEach { bytes.putShort((it.coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
        file.writeBytes(bytes.array())
    }
}
