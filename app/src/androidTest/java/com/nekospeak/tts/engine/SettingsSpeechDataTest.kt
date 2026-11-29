package com.nekospeak.tts.engine

import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.CheckVoiceData
import com.nekospeak.tts.GetSampleText
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsSpeechDataTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun checkVoiceDataAdvertisesRegionalEnglishButNotAbsentLanguage() {
        val intent = Intent(TextToSpeech.Engine.ACTION_CHECK_TTS_DATA).setPackage(ctx.packageName)
        ActivityScenario.launchActivityForResult<CheckVoiceData>(intent).use {
            val result = it.result; assertEquals(TextToSpeech.Engine.CHECK_VOICE_DATA_PASS,result.resultCode)
            val locales = result.resultData.getStringArrayListExtra(TextToSpeech.Engine.EXTRA_AVAILABLE_VOICES).orEmpty()
            assertTrue("eng-SGP missing: $locales", "eng-SGP" in locales)
            assertFalse("Starter does not speak Japanese", "jpn-JPN" in locales)
        }
    }
    @Test fun settingsGetsLocalizedSampleWithLanguageAvailabilityResult() {
        val intent = Intent("android.speech.tts.engine.GET_SAMPLE_TEXT").setPackage(ctx.packageName).putExtra("language","fra")
        ActivityScenario.launchActivityForResult<GetSampleText>(intent).use {
            val result = it.result; assertEquals(TextToSpeech.LANG_AVAILABLE,result.resultCode)
            assertTrue(result.resultData.getStringExtra(TextToSpeech.Engine.EXTRA_SAMPLE_TEXT).orEmpty().startsWith("Bonjour"))
        }
    }
}
