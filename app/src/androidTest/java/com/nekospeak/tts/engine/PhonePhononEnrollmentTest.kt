package com.nekospeak.tts.engine

import android.net.Uri
import android.os.StrictMode
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.*
import com.nekospeak.tts.engine.phonon.PhononEnrollment
import java.io.File
import java.nio.*
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class PhonePhononEnrollmentTest {
    @Test
    fun offlineReferenceBecomesSavedReaderVoiceInBothBanks() {
        val ins = InstrumentationRegistry.getInstrumentation()
        val c = ins.targetContext
        assumeTrue(
            c.packageName.endsWith(".handsetqa") &&
                InstrumentationRegistry.getArguments().getString("phoneEnrollment") == "yes",
        )
        val root = File(c.cacheDir, "phonon-phone-probe")
        val wav = File(root, "reference.wav")
        val expected = File(root, "expected.f32").readBytes()
        assertEquals(256000, expected.size)
        runBlocking { PhononEncoderPack.download(c) { _, _ -> } }
        assertTrue(PhononEncoderPack.ready(c))
        val p = PrefsManager.forApp(c)
        val saved = p.currentModel to p.currentVoice
        try {
            for ((bank, lang) in listOf(PhononImport.ID to "en", PhononLibrary.MULTI to "es")) {
                PhononTerms.accept(c, bank)
                val before = SystemClock.elapsedRealtime()
                val policy = StrictMode.getThreadPolicy()
                val id =
                    try {
                        StrictMode.setThreadPolicy(
                            StrictMode.ThreadPolicy.Builder(policy)
                                .detectNetwork()
                                .penaltyDeathOnNetwork()
                                .build(),
                        )
                        PhononEnrollment.encode(
                            c,
                            Uri.fromFile(wav),
                            "On-phone test voice",
                            bank,
                            lang,
                        )
                    } finally {
                        StrictMode.setThreadPolicy(policy)
                    }
                try {
                    val elapsed = SystemClock.elapsedRealtime() - before
                    val file =
                        if (bank == PhononLibrary.MULTI) PhononLibrary.voiceFile(c, id)
                        else
                            File(
                                c.filesDir,
                                "custom_voices/$bank/${id.substringAfterLast(':')}/voice",
                            )
                    val b = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
                    val h = b.long.toInt()
                    b.position(8 + h)
                    val got = b.asFloatBuffer()
                    val want =
                        ByteBuffer.wrap(expected).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                    assertEquals(64000, got.remaining())
                    var err = 0f
                    repeat(64000) { err = maxOf(err, abs(got.get() - want.get())) }
                    assertTrue("Tensor parity error $err", err < 0.0003f)
                    p.selectModel(bank)
                    p.currentVoice = id
                    assertTrue(id in InstalledReaderVoices.names(c, bank).orEmpty())
                    assertEquals(
                        24000,
                        readerWaveSampleRate(
                            c.packageName,
                            null,
                            if (lang == "en") "The red kite is above the garden."
                            else "Los niños leen un libro después de la escuela.",
                            frameworkVoice = id,
                            expectedLanguage = lang,
                            saveWave = File(root, "reader-$lang.wav"),
                        ),
                    )
                    android.util.Log.i(
                        "PhonePhononQA",
                        "bank=$bank locale=$lang encodingMs=$elapsed parity=$err",
                    )
                } finally {
                    if (bank == PhononImport.ID) NativeCloneVoices.remove(c, bank, id)
                    else PhononLibrary.removeCustom(c, id)
                }
            }
        } finally {
            p.selectModel(saved.first)
            p.currentVoice = saved.second
        }
    }
}
