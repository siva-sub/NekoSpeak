package com.nekospeak.tts.engine

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.synthesisVoice
import com.nekospeak.tts.engine.pocket.PocketTtsEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Run these methods as separate instrumentation invocations using the same fresh gate UUID. */
class PocketRestartTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val fixtures = File(app.cacheDir, "pocket-clone-fixtures")
    private fun directory(): File {
        val id = InstrumentationRegistry.getArguments().getString("pocketRestartId")
        assumeTrue("Requires staged full Pocket playback fixtures", id != null)
        require(java.util.UUID.fromString(id).toString() == id)
        return File(app.cacheDir, "pocket-restart-$id")
    }
    private fun engine(root: File, cloneOnly: Boolean) = PocketTtsEngine(object : ContextWrapper(app) {
        override fun getFilesDir() = root
    }, cloneOnly = cloneOnly)

    @Test fun stageSelectedClone() = runBlocking {
        val root = directory(); check(root.mkdir()) { "Use a fresh test UUID" }
        val models = File(root, "pocket/models"); check(models.mkdirs())
        for (name in listOf("mimi_encoder_int8.onnx", "text_conditioner_int8.onnx", "flow_lm_flow_int8.onnx",
            "flow_lm_main_int8.onnx", "mimi_decoder_int8.onnx", "tokenizer.model", "bos_before_voice.npy")) {
            val folder = if (name.endsWith(".onnx")) models else models.parentFile!!
            File(fixtures, name).copyTo(File(folder, name))
        }
        val encoder = engine(root, true)
        try {
            assertTrue(encoder.initialize())
            val id = requireNotNull(encoder.cloneVoice(File(fixtures, "alba.wav").path, "Restart sample"))
            File(root, "selection").writeText(id)
            File(root, "producer-pid").writeText(android.os.Process.myPid().toString())
        } finally { encoder.release() }
    }

    @Test fun restartedEngineSpeaksThenDeletesSelectedClone() = runBlocking {
        val root = directory()
        assertNotEquals(File(root, "producer-pid").readText(), android.os.Process.myPid().toString())
        val selected = File(root, "selection").readText()
        val player = engine(root, false)
        try {
            assertTrue(player.initialize())
            assertTrue(selected in player.getVoices())
            val voice = synthesisVoice("pocket_v1", null, player.getVoices(), selected)
            assertEquals(selected, voice)
            var nonSilent = false
            var frames = 0
            player.synthesize(SynthesisRequest("Hello.", voice = voice), object : TtsAudioSink {
                override fun getSampleRate() = player.getSampleRate()
                override fun isCancelled() = false
                override fun onAudioAvailable(samples: FloatArray): Boolean {
                    assertTrue(samples.all { it.isFinite() }); frames += samples.size
                    if (samples.any { kotlin.math.abs(it) > 0.0001f }) nonSilent = true
                    return true
                }
            })
            assertTrue("Expected non-silent PCM from selected clone ($frames frames)", nonSilent)
            assertTrue(player.deleteClonedVoice(selected))
            assertFalse(selected in player.getVoices())
            assertFalse(File(root, "pocket/cloned_voices/$selected.bin").exists())
            assertFalse(File(root, "pocket/voice_cache/$selected.emb").exists())
        } finally { player.release(); root.deleteRecursively() }
    }
}
