package com.nekospeak.tts

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech

/** Android Settings matches ISO3 locale strings from this activity before enabling Play sample. */
class CheckVoiceData : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val result = Intent()

        val model = com.nekospeak.tts.data.PrefsManager.forApp(this).currentModel
        val installed=com.nekospeak.tts.data.InstalledReaderVoices.names(this,model)
        val locales = com.nekospeak.tts.service.ReaderLocales.locales(model,installed.orEmpty())

        val availableVoices = ArrayList<String>()
        for (locale in locales) {
            try {
                // Format: ISO3_language-ISO3_country (e.g. "eng-USA", "kor-KOR")
                // This format is what ReadEra and other apps expect from CHECK_VOICE_DATA
                val lang = locale.isO3Language
                val country = locale.isO3Country
                if (lang.isNotEmpty() && country.isNotEmpty()) {
                    availableVoices.add("$lang-$country")
                }
            } catch (e: Exception) {
                // Ignore locales with missing ISO3 codes (shouldn't happen with standard locales)
            }
        }

        val missing = installed?.isEmpty() == true
        // The standard build also accepts an English handshake via bundled Piper.
        val ready=if(missing) arrayListOf<String>() else availableVoices
        val english = if (com.nekospeak.tts.data.DistributionModels.offlineOnly) emptyList() else
            listOf(java.util.Locale.US,java.util.Locale.getDefault()).filter { it.language=="en" && it.country.isNotEmpty() }.map { "eng-${it.isO3Country}" }
        result.putStringArrayListExtra(TextToSpeech.Engine.EXTRA_AVAILABLE_VOICES, ArrayList((ready+english).distinct()))
        result.putStringArrayListExtra(TextToSpeech.Engine.EXTRA_UNAVAILABLE_VOICES,if(missing)ArrayList(availableVoices-english.toSet()) else arrayListOf())
        val status = if (missing && com.nekospeak.tts.data.DistributionModels.offlineOnly)
            TextToSpeech.Engine.CHECK_VOICE_DATA_FAIL else TextToSpeech.Engine.CHECK_VOICE_DATA_PASS
        setResult(status, result)
        finish()
    }
}
