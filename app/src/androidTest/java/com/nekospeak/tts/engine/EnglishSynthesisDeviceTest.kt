package com.nekospeak.tts.engine

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.PrefsManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** Requires installed catalog weights; fails rather than silently skipping synthesis. */
@RunWith(AndroidJUnit4::class)
class EnglishSynthesisDeviceTest {
    @Test fun kokoroProducesEnglishAudio() = synthesize("kokoro_v1.0", "af_heart")

    @Test fun kittenProducesEnglishAudio() = synthesize("kitten2_nano_en", "kitten2:en:eleanor")

    @Test fun piperProducesEnglishAudio() = synthesize("piper_en_US-amy-low", "en_US-amy-low")

    @Test fun pocketProducesEnglishAudio() = synthesize("pocket_v1", "alba")

    private fun synthesize(
        modelId: String,
        voice: String,
    ) = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = PrefsManager(context)
        val previousModel = prefs.currentModel
        try {
            // Exercise the same preference-driven factory path as the app.
            prefs.currentModel = modelId
            val engine = EngineFactory.createEngine(context)
            try {
                assertTrue("$modelId failed to initialize; install its catalog bundle", engine.initialize())
                val chunks = mutableListOf<FloatArray>()
                val sampleRate = engine.getSampleRate()
                val start = System.nanoTime()
                engine.synthesize(
                    SynthesisRequest("Hello, I am NekoSpeak. The wind will wind the clock.", voice = voice),
                    object : TtsAudioSink {
                        override fun getSampleRate() = sampleRate

                        override fun isCancelled() = false

                        override fun onAudioAvailable(samples: FloatArray): Boolean {
                            chunks.add(samples.copyOf())
                            return true
                        }
                    },
                )
                val audio = chunks.flatMap { it.asIterable() }.toFloatArray()
                assertTrue("$modelId emitted too little PCM: ${audio.size}", audio.size > sampleRate / 2)
                assertTrue("$modelId emitted non-finite PCM", audio.all { it.isFinite() })
                val rms = sqrt(audio.sumOf { it.toDouble() * it } / audio.size)
                assertTrue("$modelId emitted silence: rms=$rms", rms > 0.001)
                val elapsedMs = (System.nanoTime() - start) / 1_000_000
                val bytes = ByteBuffer.allocate(44 + audio.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                bytes.put("RIFF".toByteArray()).putInt(36 + audio.size * 2).put("WAVEfmt ".toByteArray())
                bytes
                    .putInt(16)
                    .putShort(1)
                    .putShort(1)
                    .putInt(sampleRate)
                    .putInt(sampleRate * 2)
                    .putShort(2)
                    .putShort(16)
                bytes.put("data".toByteArray()).putInt(audio.size * 2)
                audio.forEach { bytes.putShort((it.coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
                File(context.getExternalFilesDir(null), "$modelId-english.wav").writeBytes(bytes.array())
                Log.i("EnglishSynthesisDevice", "$modelId voice=$voice rate=$sampleRate samples=${audio.size} rms=$rms synthMs=$elapsedMs")
            } finally {
                engine.release()
            }
        } finally {
            prefs.currentModel = previousModel
        }
    }
}
