package com.nekospeak.tts.service

import android.speech.tts.TextToSpeech
import com.nekospeak.tts.data.ReaderVoices
import com.nekospeak.tts.data.SpeechModelIdentity
import com.nekospeak.tts.data.VoiceDefinitions
import java.util.Locale

/** Only regional aliases for a language the chosen model speaks may enable Settings preview. */
internal object ReaderLocales {
    fun locales(model: String, installedVoices: List<String> = emptyList()): List<Locale> {
        val exact =
            when (SpeechModelIdentity.from(model)) {
                SpeechModelIdentity.Reverb,
                SpeechModelIdentity.Mithi ->
                    VoiceDefinitions.getVoicesForModel(model)
                        .map { ReaderVoices.voiceIdToLocale(it.id) }
                        .distinct()
                SpeechModelIdentity.IndicTiny ->
                    listOf(Locale.forLanguageTag(model.substringAfterLast('_') + "-IN"))
                SpeechModelIdentity.ParadeeEnglish ->
                    VoiceDefinitions.PARADEE_VOICES.map { ReaderVoices.voiceIdToLocale(it.id) }
                SpeechModelIdentity.Kitten,
                SpeechModelIdentity.Kitten2,
                SpeechModelIdentity.Phonon,
                SpeechModelIdentity.Pocket -> listOf(Locale.US)
                SpeechModelIdentity.PiperVoice ->
                    listOf(ReaderVoices.voiceIdToLocale(model.removePrefix("piper_")))
                SpeechModelIdentity.Supertonic ->
                    com.nekospeak.tts.data.SupertonicLocales.languages.map {
                        com.nekospeak.tts.data.SupertonicLocales.locale(
                            com.nekospeak.tts.data.SupertonicLocales.voice("supertonic_M1", it),
                        )
                    }
                SpeechModelIdentity.PhononMultilingual -> installedVoices.map(ReaderVoices::voiceIdToLocale)
                SpeechModelIdentity.Kokoro ->
                    installedVoices
                        .filter(com.nekospeak.tts.data.KokoroVoiceCatalog::isKokoroVoiceId)
                        .map(ReaderVoices::voiceIdToLocale)
                else -> emptyList()
            }
        val languages = exact.map { it.language }.toSet()
        return (exact +
                (ReaderVoices.supportedLanguages + Locale.getDefault()).filter {
                    it.language in languages
                })
            .distinct()
    }

    fun availability(
        model: String,
        lang: String?,
        country: String?,
        installedVoices: List<String> = emptyList(),
    ): Int {
        val matching =
            locales(model, installedVoices).filter {
                it.language.equals(lang, true) || it.isO3Language.equals(lang, true)
            }
        if (matching.isEmpty()) return TextToSpeech.LANG_NOT_SUPPORTED
        return if (
            !country.isNullOrEmpty() &&
                matching.any {
                    it.country.equals(country, true) || it.isO3Country.equals(country, true)
                }
        )
            TextToSpeech.LANG_COUNTRY_AVAILABLE
        else TextToSpeech.LANG_AVAILABLE
    }
}
