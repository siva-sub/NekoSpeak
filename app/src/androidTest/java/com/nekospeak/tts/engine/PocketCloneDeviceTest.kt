package com.nekospeak.tts.engine

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.PocketCloneFiles
import com.nekospeak.tts.engine.pocket.CloneDrafts
import com.nekospeak.tts.engine.pocket.PocketTtsEngine
import com.nekospeak.tts.engine.pocket.PocketVoiceState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PocketCloneDeviceTest {
    @Test fun encodePersistReloadAndDeletePrivateWav() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("pocketCloneFixtures") == "staged")
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtures = File(app.cacheDir, "pocket-clone-fixtures")
        val root = Files.createTempDirectory(app.cacheDir.toPath(), "clone-gate-").toFile()
        val isolated = object : ContextWrapper(app) { override fun getFilesDir() = root }
        val engine = PocketTtsEngine(isolated, cloneOnly = true)
        try {
            val model = "mimi_encoder_int8.onnx"
            File(fixtures, model).copyTo(File(root, "pocket/models/$model"))
            val drafts = CloneDrafts(File(root, "drafts"))
            val draft = File(fixtures, "alba.wav").inputStream().use(drafts::importWav)
            val claimed = requireNotNull(drafts.claim(draft))
            assertNull(drafts.claim(draft))
            assertTrue(engine.initialize())
            val id = requireNotNull(engine.cloneVoice(claimed.path, "Offline sample"))
            assertTrue(claimed.delete())
            engine.release()
            val state = File(root, "pocket/cloned_voices/$id.bin")
            val cached = File(root, "pocket/voice_cache/$id.emb")
            val reloaded = PocketVoiceState.fromBytes(state.readBytes())
            assertEquals(id, reloaded.id)
            assertEquals("Offline sample", reloaded.displayName)
            assertTrue(reloaded.numFrames > 0 && reloaded.latents.any { it != 0f })
            assertTrue(cached.length() > 0)
            assertFalse(PocketCloneFiles.delete(root, "../$id"))
            assertTrue(PocketCloneFiles.delete(root, id))
            assertFalse(state.exists())
            assertFalse(cached.exists())
        } finally {
            engine.release()
            root.deleteRecursively() // Only the fresh private test directory.
        }
    }
}
