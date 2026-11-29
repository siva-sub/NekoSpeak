package com.nekospeak.tts.engine

import android.speech.tts.TextToSpeech
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.audio.NekoTtsPreviewSpeaker
import com.nekospeak.tts.data.PrefsManager
import com.nekospeak.tts.support.SupportLogStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** Exercises the real Android TTS binding and preview helper, not direct inference. */
@RunWith(AndroidJUnit4::class)
class KokoroPreviewDeviceTest {
    @Test fun aReaderCanRequestKokoroWithoutChangingTheSavedKittenSelection() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = PrefsManager(context)
        val previousModel = prefs.currentModel
        val previousVoice = prefs.currentVoice
        try {
            prefs.currentModel = "kitten2_nano_en"
            prefs.currentVoice = "kitten2:en:danny"
            // A cold optional graph on ARM translation is much slower than bundled Piper.
            // This is a format/routing check, not a first-audio benchmark.
            assertEquals(24000, readerWaveSampleRate(context.packageName, "kokoro_v1.0", text = "Hi.", timeoutSeconds = 180))
            assertEquals("kitten2_nano_en", prefs.currentModel)
            assertEquals("kitten2:en:danny", prefs.currentVoice)
        } finally {
            prefs.currentModel = previousModel
            prefs.currentVoice = previousVoice
        }
    }

    @Test fun differentPresetPreviewsCompleteThroughTheService() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = PrefsManager(context)
        val previousModel = prefs.currentModel
        val previousVoice = prefs.currentVoice
        var client: TextToSpeech? = null
        try {
            prefs.currentModel = "kokoro_v1.0"
            prefs.currentVoice = "af_heart"
            val ready = CompletableFuture<Int>()
            instrumentation.runOnMainSync {
                client = TextToSpeech(context, { ready.complete(it) }, context.packageName)
            }
            assertEquals("Own-package TTS connection", TextToSpeech.SUCCESS, ready.get(30, TimeUnit.SECONDS).toInt())
            for (voice in listOf("af_heart", "bf_emma", "am_adam")) {
                val finished = CompletableFuture<Boolean>()
                val logFile = SupportLogStore.getLogFile(context)
                val before = if (logFile.exists()) logFile.readText().length else 0
                var result = TextToSpeech.ERROR
                instrumentation.runOnMainSync {
                    // Deliberately leave the preference/default at af_heart: the explicit
                    // preview voice must win, including after the previous preview.
                    result =
                        NekoTtsPreviewSpeaker.speak(context, prefs, client, "Hello, I am NekoSpeak.", voice) {
                            finished.complete(it)
                        }
                }
                assertEquals("Preview rejected for $voice", TextToSpeech.SUCCESS, result)
                assertTrue("Synthesis failed for $voice", finished.get(60, TimeUnit.SECONDS))
                assertTrue("Preview ignored $voice", logFile.readText().drop(before).contains("Synthesis voice=$voice model=kokoro_v1.0"))
            }
        } finally {
            instrumentation.runOnMainSync {
                client?.stop()
                client?.shutdown()
            }
            prefs.currentModel = previousModel
            prefs.currentVoice = previousVoice
        }
    }
}
