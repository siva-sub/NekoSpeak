package com.nekospeak.tts.engine

import com.nekospeak.tts.data.KokoroVoiceCatalog

object KokoroLanguageResolver {
    fun languageForVoiceId(voiceId: String?): String {
        if (voiceId.isNullOrBlank()) return "en-us"
        return KokoroVoiceCatalog.inferLanguageTag(voiceId)
    }
}
