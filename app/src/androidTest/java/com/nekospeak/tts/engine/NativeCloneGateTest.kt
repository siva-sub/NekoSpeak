package com.nekospeak.tts.engine

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.*
import java.io.File
import java.nio.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class NativeCloneGateTest {
    @Test
    fun synthesizeThroughRegisteredClones() = runBlocking {
        val ins = InstrumentationRegistry.getInstrumentation()
        val c = ins.targetContext
        assumeTrue(
            c.packageName.endsWith(".handsetqa") &&
                InstrumentationRegistry.getArguments().getString("cloneGate") == "yes",
        )
        val dir = File(c.filesDir, "catalog-benchmark")
        val ref = File(dir, "kitten2_nano_en-en.wav")
        val transcript = "The children read a book together after school."
        for (m in listOf("pocket_v1", PhononImport.ID, NativeCloneVoices.REVERB)) {
            val id =
                if (m == "pocket_v1") File(c.cacheDir, "catalog-synthetic-clone-id").readText()
                else
                    NativeCloneVoices.add(
                        c,
                        m,
                        Uri.fromFile(
                            if (m == PhononImport.ID)
                                File(c.cacheDir, "catalog-easton.safetensors")
                            else ref,
                        ),
                        "App-generated fixture",
                        transcript,
                    )
            val e = EngineFactory.createEngine(c, m)
            try {
                assertTrue(e.initialize())
                assertTrue(id in e.getVoices())
                assertTrue(id in InstalledReaderVoices.names(c, m).orEmpty())
                val langs = if (m == NativeCloneVoices.REVERB) listOf("en", "es") else listOf("en")
                for (lang in langs) {
                    val v = if (lang == "es") id.replace("reverb:en_", "reverb:es_") else id
                    val route =
                        ReaderModelInventory(c).banks(m, m, e.getVoices()).first { it.model == m }
                    assertTrue(v in route.voices)
                    val pcm = java.io.ByteArrayOutputStream()
                    e.synthesize(
                        SynthesisRequest(
                            if (lang == "en") "We can hear the sound of the river."
                            else "Los niños leen un libro después de la escuela.",
                            v,
                            1f,
                            lang,
                        ),
                        object : TtsAudioSink {
                            override fun getSampleRate() = 24000

                            override fun isCancelled() = false

                            override fun onAudioAvailable(samples: FloatArray): Boolean {
                                pcm.write(Pcm16.encode(samples, false))
                                return true
                            }
                        },
                    )
                    val audio = pcm.toByteArray()
                    check(audio.size > 24000 && audio.any { it != 0.toByte() })
                    val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                    h.put("RIFF".toByteArray())
                        .putInt(36 + audio.size)
                        .put("WAVEfmt ".toByteArray())
                        .putInt(16)
                        .putShort(1)
                        .putShort(1)
                        .putInt(24000)
                        .putInt(48000)
                        .putShort(2)
                        .putShort(16)
                        .put("data".toByteArray())
                        .putInt(audio.size)
                    File(dir, "clone-$m-$lang.wav").outputStream().use {
                        it.write(h.array())
                        it.write(audio)
                    }
                }
            } finally {
                e.release()
                if (m != "pocket_v1") NativeCloneVoices.remove(c, m, id)
            }
        }
    }
}
