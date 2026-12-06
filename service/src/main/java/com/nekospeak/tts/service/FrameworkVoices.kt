package com.nekospeak.tts.service

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.util.Log
import com.nekospeak.tts.data.PrefsManager
import com.nekospeak.tts.data.DistributionModels
import com.nekospeak.tts.data.ReaderVoices
import com.nekospeak.tts.data.ReaderVoices.voiceIdToLocale
import com.nekospeak.tts.engine.TtsEngine

/** Android voice discovery reports installed presets without starting native speech generation when possible. */
internal class FrameworkVoices(
    private val context: android.content.Context, private val prefs: PrefsManager, private val activeEngine: () -> TtsEngine?,
    private val readyEngine: () -> TtsEngine?,
) {
    private companion object { const val TAG = "NekoTtsService" }
    private val currentEngine get() = activeEngine()
    private fun installed(model: String) = com.nekospeak.tts.data.InstalledReaderVoices.names(context,model)

    // Even a Tamil-only selected bank must let an English-configured reader bind before it submits Tamil text.
    private fun english(lang:String?) = com.nekospeak.tts.data.SelectionScript.normalize(lang) == "en"
    private val amy = com.nekospeak.tts.data.EngineSelection.BUNDLED_VOICE

    fun onIsLanguageAvailable(
        lang: String?,
        country: String?,
        variant: String?,
    ): Int {
        val bank=installed(prefs.currentModel)
        val availability=ReaderLocales.availability(prefs.currentModel,lang,country,bank.orEmpty())
        if(!DistributionModels.offlineOnly && english(lang) && (bank?.isEmpty()==true || availability<0))return TextToSpeech.LANG_AVAILABLE
        return if(bank?.isEmpty()==true) TextToSpeech.LANG_MISSING_DATA else availability
    }

    fun onGetDefaultVoiceNameFor(
        lang: String?,
        country: String?,
        variant: String?,
    ): String? {
        return try {
            val model = prefs.currentModel
            val available = installed(model) ?: currentEngine?.takeIf { it.isInitialized() }?.getVoices()
                ?: com.nekospeak.tts.data.VoiceDefinitions.getVoicesForModel(model).map { it.id }
            if (DistributionModels.offlineOnly && ReaderLocales.availability(model, lang, country, available) < 0) return null
            if (!DistributionModels.offlineOnly && english(lang) && available.none { voiceIdToLocale(it).language == "en" }) amy else if (available.isEmpty()) null else
                ReaderVoices.defaultVoice(lang, country, available, prefs.currentVoice)
        } catch (e: Exception) {
            Log.e(TAG, "Error getting default voice", e)
            prefs.currentVoice
        }
    }

    // Unlike onIsLanguageAvailable, the two voice callbacks are SUCCESS (0) / ERROR (-1).
    // Returning LANG_COUNTRY_AVAILABLE (1) causes Android setLanguage and setVoice to fail.
    fun onIsValidVoiceName(voiceName: String?): Int {
        if (voiceName.isNullOrBlank()) return TextToSpeech.ERROR
        if (!DistributionModels.offlineOnly && voiceName == amy) return TextToSpeech.SUCCESS
        val available = installed(prefs.currentModel) ?: currentEngine?.takeIf { it.isInitialized() }?.getVoices()
        val valid = available?.contains(voiceName)
            ?: com.nekospeak.tts.data.SpeechModelDefaults.acceptsVoice(prefs.currentModel, voiceName)
        return if (valid) TextToSpeech.SUCCESS else TextToSpeech.ERROR
    }

    // Voice selection is per client/request. A reader must not overwrite the app’s saved voice.
    fun onLoadVoice(voiceName: String?) = onIsValidVoiceName(voiceName)

    fun onGetLanguage(): Array<String> {
        // Report the current engine's default locale based on the active voice
        val currentVoice = prefs.currentVoice
        val locale = voiceIdToLocale(currentVoice)
        return arrayOf(
            locale.isO3Language,
            locale.isO3Country,
            locale.variant ?: "",
        )
    }

    fun onLoadLanguage(
        lang: String?,
        country: String?,
        variant: String?,
    ): Int = onIsLanguageAvailable(lang, country, variant)

    fun onGetVoices(): List<Voice> {
        // Static preset banks need no ORT/native initialization just to populate Settings.
        val model = prefs.currentModel
        val fixed = installed(model)
        val names = fixed ?: readyEngine()?.getVoices() ?: listOf(prefs.currentVoice)
        return (if(!DistributionModels.offlineOnly && names.none { voiceIdToLocale(it).language == "en" }) names+amy else names).map { name ->
            val locale = voiceIdToLocale(name)
            Voice(
                name,
                locale,
                Voice.QUALITY_VERY_HIGH,
                Voice.LATENCY_NORMAL,
                false,
                emptySet(),
            )
        }
    }
}
