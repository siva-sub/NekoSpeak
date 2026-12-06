package com.nekospeak.tts.data

enum class SpeechModelIdentity {
    Kokoro, Kitten, Kitten2, Phonon, PhononMultilingual, Reverb, IndicTiny, Mithi, Pocket, Supertonic, Moss, ParadeeEnglish, PiperVoice, LegacyPiper, RemovedOmniVoice, Unknown;

    companion object {
        val indicModels = setOf("indic_tiny_hi", "indic_tiny_ta", "indic_tiny_bn", "indic_tiny_te", "indic_tiny_ml", "indic_tiny_gu", "indic_tiny_pa", "indic_tiny_kn", "indic_tiny_mr", "indic_tiny_as", "indic_tiny_or", "indic_tiny_en")
        const val PARADEE_ENGLISH_ID = "paradee_v1.3_en"
        fun from(modelId: String): SpeechModelIdentity = when (modelId) {
            "kokoro_v1.0" -> Kokoro
            "kitten_nano" -> Kitten
            "kitten2_mini_en", "kitten2_nano_en" -> Kitten2
            "mithi_tiny", "mithi_edge", "mithi_flash" -> Mithi
            "reverb_q8" -> Reverb
            "phonon_40m_en" -> Phonon
            "phonon_multi_onnx" -> PhononMultilingual
            "pocket_v1" -> Pocket
            "supertonic" -> Supertonic
            "moss_nano" -> Moss
            PARADEE_ENGLISH_ID -> ParadeeEnglish
            else -> when {
                modelId in indicModels -> IndicTiny
                modelId.startsWith("piper_") -> PiperVoice
                // The factory accepts these IDs, but the voice catalog does not.
                modelId.startsWith("piper") -> LegacyPiper
                modelId.startsWith("omnivoice", ignoreCase = true) -> RemovedOmniVoice
                else -> Unknown
            }
        }
    }
}
