package com.nekospeak.tts.engine

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.SpeechModelIdentity
import com.nekospeak.tts.data.DistributionModels
import com.nekospeak.tts.data.VoiceDefinitions
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.CopyOnWriteArrayList

/** Through Android's TTS client: explicit selection, saved selection, then a real bundled voice. */
@RunWith(AndroidJUnit4::class)
class ParadeeServiceFailureTest {
    @Test fun rejectedRequestsDoNotProduceAudioOrPoisonTheNextRequest() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = app.getSharedPreferences("nekospeak_prefs", Context.MODE_PRIVATE)
        val previous = prefs.getString("current_model", null)
        val registered = SpeechModelIdentity.PARADEE_ENGLISH_ID
        val piper = "piper_en_US-amy-low"
        val init = CountDownLatch(1)
        var status = TextToSpeech.ERROR
        val client = TextToSpeech(app, { status = it; init.countDown() }, app.packageName)
        val ends = CopyOnWriteArrayList<Pair<String,Int>>()
        val audio = CopyOnWriteArrayList<String>()
        val ready = true // Shared production engine provisions the pinned bundled assets.
        val ids = listOf("explicit-file", "saved-speak", "legacy-file")
        val nonSilent = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val latches = ids.associateWith { CountDownLatch(1) }
        val file = File.createTempFile("paradee-service", ".wav", app.cacheDir)
        try {
            assertTrue(init.await(60, TimeUnit.SECONDS)); assertEquals(TextToSpeech.SUCCESS, status)
            if (DistributionModels.offlineOnly) {
                assertEquals(VoiceDefinitions.PARADEE_VOICES.map { it.id }.toSet(), client.voices.map { it.name }.toSet())
            }
            client.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) {}
                override fun onAudioAvailable(id: String, bytes: ByteArray) { if (bytes.isNotEmpty()) audio.add(id); if (bytes.any { it != 0.toByte() }) nonSilent.add(id) }
                override fun onDone(id: String) { ends.add(id to TextToSpeech.SUCCESS); latches[id]?.countDown() }
                @Deprecated("Legacy callback") override fun onError(id: String) { onError(id, TextToSpeech.ERROR) }
                override fun onError(id: String, code: Int) { ends.add(id to code); latches[id]?.countDown() }
            })
            for (id in ids) {
                if (id != "legacy-file") assertTrue(prefs.edit().putString("current_model", if (id == "saved-speak") registered else piper).commit())
                val params = Bundle().apply {
                    if (id == "explicit-file") putString("${app.packageName}.modelId", registered)
                    if (id == "legacy-file") putString("${app.packageName}.modelId", piper)
                    putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, id)
                }
                assertEquals(TextToSpeech.SUCCESS, if (id == "saved-speak") client.speak("The blue door.", TextToSpeech.QUEUE_ADD, params, id)
                    else client.synthesizeToFile("The red kite.", params, file, id))
                assertTrue("No terminal callback: $id", latches.getValue(id).await(90, TimeUnit.SECONDS))
            }
            val code = if (ready) TextToSpeech.SUCCESS else TextToSpeech.ERROR_NOT_INSTALLED_YET
            android.util.Log.i("ParadeeClient", "verified=$ready ends=$ends audio=${audio.distinct()} nonSilent=$nonSilent")
            val legacyStatus = if (DistributionModels.offlineOnly) TextToSpeech.ERROR_INVALID_REQUEST else TextToSpeech.SUCCESS
            assertEquals(listOf("explicit-file" to code, "saved-speak" to code, "legacy-file" to legacyStatus), ends.toList())
            assertEquals(registered, prefs.getString("current_model", null))
            val expectedAudio = if (DistributionModels.offlineOnly) setOf("explicit-file", "saved-speak")
                else if (ready) ids.toSet() else setOf("legacy-file")
            assertEquals(expectedAudio, audio.toSet())
            assertEquals(expectedAudio, nonSilent.toSet())
        } finally {
            client.shutdown()
            prefs.edit().putString("current_model", previous).commit()
            file.delete()
        }
    }
}
