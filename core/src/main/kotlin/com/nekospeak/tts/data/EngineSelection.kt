package com.nekospeak.tts.data

/** Identity and access rules differ: a stored legacy Piper ID is not a safe external request. */
object EngineSelection {
    const val DEFAULT = "kokoro_v1.0"
    const val BUNDLED_PIPER = "piper_en_US-amy-low"
    const val BUNDLED_VOICE = "en_US-amy-low"
    private val externalPiper = Regex("piper_[A-Za-z0-9_-]{1,128}")

    fun permitsExternalId(id: String): Boolean = when (SpeechModelIdentity.from(id)) {
        SpeechModelIdentity.PiperVoice -> externalPiper.matches(id)
        SpeechModelIdentity.Reverb, SpeechModelIdentity.Mithi, SpeechModelIdentity.IndicTiny, SpeechModelIdentity.Kokoro, SpeechModelIdentity.Kitten2, SpeechModelIdentity.Phonon, SpeechModelIdentity.PhononMultilingual, SpeechModelIdentity.Supertonic,
        SpeechModelIdentity.Pocket, SpeechModelIdentity.ParadeeEnglish -> true
        SpeechModelIdentity.Kitten, SpeechModelIdentity.LegacyPiper, SpeechModelIdentity.Unknown, SpeechModelIdentity.Moss,
        SpeechModelIdentity.RemovedOmniVoice -> false
    }
}
