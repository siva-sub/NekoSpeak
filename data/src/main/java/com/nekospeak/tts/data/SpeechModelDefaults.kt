package com.nekospeak.tts.data

/** Model selection owns the compatible voice and frontend; phonemizers are not engines. */
object SpeechModelDefaults {
    fun voice(modelId: String): String =
        when (SpeechModelIdentity.from(modelId)) {
            SpeechModelIdentity.ParadeeEnglish -> "af_heart"
            SpeechModelIdentity.Pocket -> "alba"
            SpeechModelIdentity.Reverb -> "reverb:en_female_narrator"
            SpeechModelIdentity.Mithi -> "mithi:en:charvi"
            SpeechModelIdentity.IndicTiny -> "indic:${modelId.substringAfterLast('_')}:female"
            SpeechModelIdentity.PhononMultilingual -> PhononLibrary.starters.first{it.language=="en"}.multiId
            SpeechModelIdentity.Phonon -> "phonon:en:default"
            SpeechModelIdentity.Kitten2 -> "kitten2:en:eleanor"
            SpeechModelIdentity.Kitten -> "expr-voice-2-f"
            SpeechModelIdentity.Supertonic -> "supertonic_M1"
            SpeechModelIdentity.Moss -> EngineSelection.BUNDLED_VOICE
            SpeechModelIdentity.PiperVoice -> modelId.removePrefix("piper_")
            SpeechModelIdentity.Kokoro, SpeechModelIdentity.LegacyPiper,
            SpeechModelIdentity.RemovedOmniVoice, SpeechModelIdentity.Unknown -> KokoroVoiceCatalog.DEFAULT_VOICE_ID
        }

    fun acceptsVoice(
        modelId: String,
        voiceId: String,
    ): Boolean =
        when (SpeechModelIdentity.from(modelId)) {
            SpeechModelIdentity.ParadeeEnglish -> VoiceDefinitions.PARADEE_VOICES.any { it.id == voiceId }
            SpeechModelIdentity.Kokoro -> {
                KokoroVoiceCatalog.isKokoroVoiceId(voiceId)
            }

            SpeechModelIdentity.Reverb -> VoiceDefinitions.getVoicesForModel(modelId).any{it.id==voiceId} || Regex("reverb:(en|de|es|fr|it|pl|pt)_c[a-f0-9]{32}").matches(voiceId)
            SpeechModelIdentity.Mithi, SpeechModelIdentity.IndicTiny -> VoiceDefinitions.getVoicesForModel(modelId).any { it.id == voiceId }
            SpeechModelIdentity.PhononMultilingual -> PhononLibrary.entry(voiceId)!=null || PhononLibrary.isCustomVoice(voiceId)
            SpeechModelIdentity.Phonon -> voiceId == "phonon:en:default" || Regex("phonon:en:c[a-f0-9]{32}").matches(voiceId)
            SpeechModelIdentity.Kitten2 -> VoiceDefinitions.getVoicesForModel(modelId).any { it.id == voiceId }
            SpeechModelIdentity.Kitten -> {
                VoiceDefinitions.getVoicesForModel(modelId).any { it.id == voiceId || it.name == voiceId }
            }

            SpeechModelIdentity.Pocket -> {
                VoiceDefinitions.POCKET_VOICES.any { it.id == voiceId } ||
                    VoiceDefinitions.CELEBRITY_VOICES.any { it.id == voiceId } || voiceId.startsWith("cloned_")
            }

            SpeechModelIdentity.Supertonic -> {
                VoiceDefinitions.SUPERTONIC_VOICES.any { it.id == voiceId.substringBefore('@') } && ('@' !in voiceId || voiceId.substringAfter('@') in SupertonicLocales.languages)
            }

            SpeechModelIdentity.Moss -> false

            SpeechModelIdentity.PiperVoice -> {
                voiceId == modelId.removePrefix("piper_")
            }

            SpeechModelIdentity.LegacyPiper, SpeechModelIdentity.RemovedOmniVoice, SpeechModelIdentity.Unknown -> {
                false
            }
        }

    fun frontendDescription(modelId: String): String =
        when (SpeechModelIdentity.from(modelId)) {
            SpeechModelIdentity.ParadeeEnglish -> "Misaki pronunciation and embedded Paradee voice IDs (US/UK English, Spanish, French, Hindi)."
            SpeechModelIdentity.Kokoro -> "Automatic pronunciation: Misaki; US-English BART when installed, mapped eSpeak fallback otherwise. Preset voices; no cloning."
            SpeechModelIdentity.Reverb -> "Reverb Q8 audio.cpp CPU renderer · use spelled-out numbers and a preset matching the text language."
            SpeechModelIdentity.Mithi -> "Oomni Mithi reader, autoregressive prosody writer and decoder. Choose a language-specific preset."
            SpeechModelIdentity.IndicTiny -> "Language-specific text encoder, Matcha flow and Vocos; female and male presets."
            SpeechModelIdentity.PhononMultilingual -> "Gradium multilingual ONNX · choose a matching English, French, German, Spanish or Portuguese speaker. Write numbers as words for best results."
            SpeechModelIdentity.Phonon -> "Gradium English tokenizer and Mimi decoder. Use a compatible Gradium voice file or create a voice locally with the optional experimental encoder."
            SpeechModelIdentity.Kitten2 -> "English Misaki frontend, Kitten v2 vocabulary and English style bank."
            SpeechModelIdentity.Kitten -> "Automatic pronunciation: raw English eSpeak, using Kitten's own tokens."
            SpeechModelIdentity.PiperVoice, SpeechModelIdentity.LegacyPiper -> "Automatic pronunciation: the voice's eSpeak language and phoneme map."
            SpeechModelIdentity.Pocket -> "Built-in text tokenizer and voice encoder; no separate phonemizer needed."
            SpeechModelIdentity.Moss -> "Retired model. Existing recordings are kept."
            SpeechModelIdentity.Supertonic -> "Built-in multilingual text processing; no separate phonemizer needed."
            SpeechModelIdentity.RemovedOmniVoice, SpeechModelIdentity.Unknown -> "Model-specific text processing."
        }
}
