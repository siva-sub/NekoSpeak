package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.engine.nanoedge.NanoEdgeEngine
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Test

class NanoEdgeDeviceTest {
    @Test fun synthesizeWithoutDiagnosticCurves() = runBlocking {
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "nanoedge-runtime")
        check(!File(dir, "jitter").exists()) { "Runtime test directory must not contain diagnostic jitter" }
        val engine = NanoEdgeEngine(dir)
        try {
            check(engine.initialize())
            for ((text, voice) in listOf("The red kite is rising." to "af_heart", "The blue kite is falling." to "bf_emma", "The green bird is flying." to "af_heart", "Unsupported!" to "af_heart")) {
                var count = 0
                val sink = object : TtsAudioSink {
                    override fun getSampleRate() = 24000
                    override fun isCancelled() = false
                    override fun onAudioAvailable(samples: FloatArray): Boolean {
                        check(samples.all { it.isFinite() } && samples.any { it != 0f }); count += samples.size
                        return true
                    }
                }
                val error = runCatching { engine.synthesize(SynthesisRequest(text, voice), sink) }.exceptionOrNull()
                if (text == "Unsupported!") check(error is IllegalArgumentException && count == 0)
                else { if (error != null) throw error; check(count > 0) }
            }
        } finally { engine.release() }
    }
}
