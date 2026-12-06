package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.engine.nanoedge.NanoEdgeCpuPipeline
import com.nekospeak.tts.engine.nanoedge.NanoEdgeEngine
import com.nekospeak.tts.engine.nanoedge.NanoEdgeEnglishInput
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class NanoEdgeReferenceParityTest {
    private val dir get() = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "nanoedge")
    private fun JSONArray.longs() = LongArray(length()) { getLong(it) }

    @Test fun compareBothInputsAndRejectInvalidAudio() = runBlocking {
        val rows = JSONArray(File(dir, "expected-jitter.json").readText())
        assertEquals(2, rows.length())
        val frontend = NanoEdgeEnglishInput(dir)
        for (i in 0 until rows.length()) {
            val r = rows.getJSONObject(i)
            val req = SynthesisRequest(r.getString("text"), voice = r.getString("voice"))
            val (ids, tags, style) = frontend.prepare(req.text, requireNotNull(req.voice))
            assertArrayEquals(r.getJSONArray("ids").longs(), ids)
            assertArrayEquals(r.getJSONArray("tags").longs(), tags)
            val seen = mutableSetOf<String>()
            NanoEdgeCpuPipeline(dir) { name, tensor ->
                seen += name
                if (name == "dur") {
                    val buf = tensor.longBuffer
                    assertArrayEquals(r.getJSONArray("dur").getJSONArray(0).longs(), LongArray(buf.remaining()).also { buf.get(it) })
                } else {
                    val ref = r.getJSONObject("tensors").getJSONObject(name)
                    assertArrayEquals(ref.getJSONArray("shape").longs(), tensor.info.shape)
                    val buf = tensor.floatBuffer
                    val probe = ref.getJSONArray("probe")
                    for (j in 0 until probe.length()) {
                        val expected = probe.getDouble(j)
                        val index = j * (buf.remaining()-1) / (probe.length()-1)
                        assertEquals("$name probe $j", expected, buf.get(index).toDouble(), 1e-5 + 1e-4*abs(expected))
                    }
                }
            }.use { it.run(ids, tags, style, 1f, true) {} }
            assertEquals(setOf("style","hidden","feat","dur","asr","f0","energy","waveform"),seen)
            for (diagnostic in listOf(false,true)) {
                var count = 0
                val sink = object : TtsAudioSink {
                    override fun getSampleRate() = 24000
                    override fun isCancelled() = false
                    override fun onAudioAvailable(samples: FloatArray): Boolean {
                        assertTrue(samples.all { it.isFinite() } && samples.any { it != 0f })
                        count += samples.size
                        return true
                    }
                }
                val engine = NanoEdgeEngine(dir, diagnostic)
                try {
                    assertTrue(engine.initialize())
                    val failure = runCatching { engine.synthesize(req,sink) }.exceptionOrNull()
                    if (diagnostic) { assertNull(failure); assertEquals(r.getInt("waveform_finite"), count) }
                    else { assertEquals("Invalid nano-edge decoder waveform",failure?.message); assertEquals(0,count) }
                } finally { engine.release() }
            }
        }
    }

    @Test fun missingResourcesFail() = runBlocking {
        val engine = NanoEdgeEngine(File(dir,"missing-files"))
        try { assertTrue(runCatching { engine.initialize() }.isFailure) } finally { engine.release() }
    }
}
