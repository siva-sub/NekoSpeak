package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class CatalogPlaybackDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun newPiperSpeaker() { assertEquals(22050, readerWaveSampleRate(context.packageName,"piper_af_ZA-google-medium", "Goeie dag.", 150)) }
    @Test fun paradee() { assertEquals(24000, readerWaveSampleRate(context.packageName,"paradee_v1.3_en", "I have three apples.")) }
    @Test fun paradeeLanguages() {
        for ((voice,text) in listOf("bf_isabella" to "Good morning.", "ff_siwis" to "Bonjour.", "em_alex" to "Hola.", "hf_alpha" to "नमस्ते।"))
            assertEquals(24000, readerWaveSampleRate(context.packageName,"paradee_v1.3_en",text,120,voice))
    }
    @Test fun kitten2() { assertEquals(24000, readerWaveSampleRate(context.packageName,"kitten2_mini_en", "Hello there.", 150)) }
    @Test fun phonon40() { assertEquals(24000, readerWaveSampleRate(context.packageName,"phonon_40m_en", "Hello from Phonon.", 180)) }
    @Test fun firstRunAndRetiredMoss() {
        val raw = context.getSharedPreferences("nekospeak_prefs",0)
        val model = raw.getString("current_model",null); val voice = raw.getString("current_voice",null)
        try {
            raw.edit().remove("current_model").remove("current_voice").commit()
            var prefs = com.nekospeak.tts.data.PrefsManager(context)
            val starter = com.nekospeak.tts.data.PrefsManager.offlineStarter
            assertEquals(starter,prefs.currentModel); assertEquals(com.nekospeak.tts.data.SpeechModelDefaults.voice(starter),prefs.currentVoice)
            assertEquals(if (starter.startsWith("piper_")) 16000 else 24000,readerWaveSampleRate(context.packageName,null))
            raw.edit().putString("current_model","moss_nano").putString("current_voice","moss_cloned_test").commit()
            prefs = com.nekospeak.tts.data.PrefsManager(context); assertEquals("piper_en_US-amy-low",prefs.currentModel); assertEquals("en_US-amy-low",prefs.currentVoice)
        } finally { raw.edit().putString("current_model",model).putString("current_voice",voice).commit() }
    }
}
