package com.nekospeak.tts.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.*
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class NativeVoiceRemovalTest {
    @Test fun deletionOnlyRemovesTheChosenPrivateVoiceAndItsAliases() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        require(base.packageName.endsWith(".handsetqa"))
        val root = java.nio.file.Files.createTempDirectory(base.cacheDir.toPath(), "clone-removal-").toFile()
        val prefix = UUID.randomUUID().toString()
        val ctx = object : ContextWrapper(base) {
            override fun getFilesDir() = root
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(prefix + name, mode)
        }
        try {
            val prefs = PrefsManager(ctx)
            val reader = ReaderPreferences(ctx)
            val key = "c" + UUID.randomUUID().toString().replace("-", "")
            val model = NativeCloneVoices.REVERB
            val folder = File(root, "custom_voices/$model/$key").apply { mkdirs() }
            File(folder, "reference.wav").writeBytes(byteArrayOf(1))
            File(folder, "transcript").writeText("QA")
            File(folder, "name").writeText("QA")
            val en = "reverb:en_$key"; val es = "reverb:es_$key"
            prefs.selectModel(model, es); reader.remember(model, en); reader.remember(model, es)
            reader.remember(model, "reverb:fr_female_standard")
            assertTrue(NativeCloneVoices.removeSaved(ctx, model, en))
            assertFalse(folder.exists()); assertEquals(SpeechModelDefaults.voice(model), prefs.currentVoice)
            assertNull(reader.preferred("en")); assertNull(reader.preferred("es")); assertNotNull(reader.preferred("fr"))
            val bank = PhononImport.ID; val id = "phonon:en:$key"
            val private = File(root, "custom_voices/$bank/$key").apply { mkdirs() }
            File(private, "name").writeText("QA")
            val linked = File(root, "phonon40/voices/$key.safetensors").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1)) }
            assertFalse(NativeCloneVoices.removeSaved(ctx, bank, "phonon:en:default"))
            assertTrue(NativeCloneVoices.removeSaved(ctx, bank, id)); assertFalse(private.exists()); assertFalse(linked.exists())
            assertEquals(model, prefs.currentModel); assertEquals(SpeechModelDefaults.voice(model), prefs.currentVoice)
        } finally {
            root.deleteRecursively()
            base.deleteSharedPreferences(prefix + "nekospeak_prefs"); base.deleteSharedPreferences(prefix + "nekospeak_reader")
        }
    }
}
