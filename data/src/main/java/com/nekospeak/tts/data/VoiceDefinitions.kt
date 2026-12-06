package com.nekospeak.tts.data

data class VoiceDefinition(
    val id: String,
    val name: String,
    val gender: String, // "Male" or "Female"
    val region: String = "US",
    val description: String? = null,
    val sampleUrl: String? = null, // Link to HuggingFace sample
    val modelType: String, // "pocket_v1", "kokoro_v1.0", "kitten_nano"
)

object VoiceDefinitions {
    // Pocket-TTS Standard Voices (Kyutai) - All speak English only
    val POCKET_VOICES =
        listOf(
            VoiceDefinition(
                "alba",
                "Alba",
                "Male",
                "English",
                "Casual speaking style",
                "https://huggingface.co/kyutai/tts-voices/blob/main/alba-mackenna/casual.wav",
                "pocket_v1",
            ),
            VoiceDefinition(
                "marius",
                "Marius",
                "Male",
                "English",
                "Selfie (Voice Donation)",
                "https://huggingface.co/kyutai/tts-voices/blob/main/voice-donations/Selfie.wav",
                "pocket_v1",
            ),
            VoiceDefinition(
                "javert",
                "Javert",
                "Male",
                "English",
                "Butter (Voice Donation)",
                "https://huggingface.co/kyutai/tts-voices/blob/main/voice-donations/Butter.wav",
                "pocket_v1",
            ),
            VoiceDefinition(
                "jean",
                "Jean",
                "Male",
                "English",
                "EARS p010 speaker",
                "https://huggingface.co/kyutai/tts-voices/blob/main/ears/p010/freeform_speech_01.wav",
                "pocket_v1",
            ),
            VoiceDefinition(
                "fantine",
                "Fantine",
                "Female",
                "English",
                "VCTK speaker p244",
                "https://huggingface.co/kyutai/tts-voices/blob/main/vctk/p244_023.wav",
                "pocket_v1",
            ),
            VoiceDefinition(
                "cosette",
                "Cosette",
                "Female",
                "English",
                "Expresso - Confused",
                "https://huggingface.co/kyutai/tts-voices/blob/main/expresso/ex04-ex02_confused_001_channel1_499s.wav",
                "pocket_v1",
            ),
            VoiceDefinition(
                "eponine",
                "Eponine",
                "Female",
                "English",
                "VCTK speaker p262",
                "https://huggingface.co/kyutai/tts-voices/blob/main/vctk/p262_023.wav",
                "pocket_v1",
            ),
            VoiceDefinition(
                "azelma",
                "Azelma",
                "Female",
                "English",
                "VCTK speaker p303",
                "https://huggingface.co/kyutai/tts-voices/blob/main/vctk/p303_023.wav",
                "pocket_v1",
            ),
        )

    // Retain previously installed Jean/Cosette without auto-distributing NC recordings.
    fun pocketPresets(context: android.content.Context) = POCKET_VOICES.filter {
        it.id !in setOf("jean", "cosette") || java.io.File(context.filesDir, "pocket/voices/${it.id}.wav").isFile
    }

    // Fallback Kokoro voices used before the voice pack is installed.
    val KOKORO_VOICES = KokoroVoiceCatalog.fallbackVoiceDefinitions

    // Celebrity Voices (Downloaded on-demand from HuggingFace)
    // WARNING: Celebrity voice cloning raises ethical/legal concerns. Use responsibly.
    val CELEBRITY_VOICES = if (DistributionModels.offlineOnly) emptyList() else
        listOf(
            // Politicians
            VoiceDefinition("celebrity_trump", "Donald Trump", "Male", "US", "⭐ Former US President", null, "pocket_v1"),
            VoiceDefinition("celebrity_biden", "Joe Biden", "Male", "US", "⭐ US President", null, "pocket_v1"),
            VoiceDefinition("celebrity_obama", "Barack Obama", "Male", "US", "⭐ Former US President", null, "pocket_v1"),
            VoiceDefinition("celebrity_hillary", "Hillary Clinton", "Female", "US", "⭐ Former Secretary of State", null, "pocket_v1"),
            VoiceDefinition("celebrity_kamala", "Kamala Harris", "Female", "US", "⭐ US Vice President", null, "pocket_v1"),
            // Tech Leaders
            VoiceDefinition("celebrity_musk", "Elon Musk", "Male", "US", "⭐ Tech Entrepreneur", null, "pocket_v1"),
            VoiceDefinition("celebrity_bill_gates", "Bill Gates", "Male", "US", "⭐ Microsoft co-founder", null, "pocket_v1"),
            VoiceDefinition("celebrity_zuckerberg", "Mark Zuckerberg", "Male", "US", "⭐ Meta CEO", null, "pocket_v1"),
            VoiceDefinition("celebrity_jensen", "Jensen Huang", "Male", "US", "⭐ NVIDIA CEO", null, "pocket_v1"),
            // Media & Authors
            VoiceDefinition("celebrity_oprah", "Oprah Winfrey", "Female", "US", "⭐ Media Personality", null, "pocket_v1"),
            VoiceDefinition("celebrity_jk_rowling", "J.K. Rowling", "Female", "UK", "⭐ Harry Potter Author", null, "pocket_v1"),
            // Activists & Others
            VoiceDefinition("celebrity_greta", "Greta Thunberg", "Female", "Swedish", "⭐ Climate Activist", null, "pocket_v1"),
            VoiceDefinition("celebrity_tate", "Andrew Tate", "Male", "UK", "⭐ Internet Personality", null, "pocket_v1"),
        )

    // Supertonic built-in voices (M1–M5 male, F1–F5 female). 31 languages each.
    val SUPERTONIC_VOICES =
        listOf(
            VoiceDefinition("supertonic_M1", "Supertonic M1", "Male", "31 langs", "Warm male voice", null, "supertonic"),
            VoiceDefinition("supertonic_M2", "Supertonic M2", "Male", "31 langs", "Clear male voice", null, "supertonic"),
            VoiceDefinition("supertonic_M3", "Supertonic M3", "Male", "31 langs", "Soft male voice", null, "supertonic"),
            VoiceDefinition("supertonic_M4", "Supertonic M4", "Male", "31 langs", "Deep male voice", null, "supertonic"),
            VoiceDefinition("supertonic_M5", "Supertonic M5", "Male", "31 langs", "Bright male voice", null, "supertonic"),
            VoiceDefinition("supertonic_F1", "Supertonic F1", "Female", "31 langs", "Warm female voice", null, "supertonic"),
            VoiceDefinition("supertonic_F2", "Supertonic F2", "Female", "31 langs", "Clear female voice", null, "supertonic"),
            VoiceDefinition("supertonic_F3", "Supertonic F3", "Female", "31 langs", "Soft female voice", null, "supertonic"),
            VoiceDefinition("supertonic_F4", "Supertonic F4", "Female", "31 langs", "Bright female voice", null, "supertonic"),
            VoiceDefinition("supertonic_F5", "Supertonic F5", "Female", "31 langs", "Energetic female voice", null, "supertonic"),
        )

    val KITTEN2_VOICES = listOf(
        VoiceDefinition("kitten2:en:eleanor", "Eleanor", "Female", "US", "Somber historian (female)", null, "kitten2_mini_en"),
        VoiceDefinition("kitten2:en:martha", "Martha", "Female", "US", "Weathered radio journalist (female)", null, "kitten2_mini_en"),
        VoiceDefinition("kitten2:en:serena", "Serena", "Female", "US", "Gentle yoga instructor (female)", null, "kitten2_mini_en"),
        VoiceDefinition("kitten2:en:iris", "Iris", "Female", "US", "Hushed museum guide (female)", null, "kitten2_mini_en"),
        VoiceDefinition("kitten2:en:grace", "Grace", "Female", "US", "Soothing nurse (female)", null, "kitten2_mini_en"),
        VoiceDefinition("kitten2:en:edith", "Edith", "Female", "US", "Elderly grandmother soft (female)", null, "kitten2_mini_en"),
        VoiceDefinition("kitten2:en:diana", "Diana", "Female", "US", "Stern military officer (female)", null, "kitten2_mini_en"),
        VoiceDefinition("kitten2:en:otis", "Otis", "Male", "US", "Rumbling blues musician (male)", null, "kitten2_mini_en"),
        VoiceDefinition("kitten2:en:vincent", "Vincent", "Male", "US", "Hushed museum guide (male)", null, "kitten2_mini_en"),
        VoiceDefinition("kitten2:en:max", "Max", "Male", "US", "Energetic sports announcer (male)", null, "kitten2_mini_en"),
        VoiceDefinition("kitten2:en:danny", "Danny", "Male", "US", "Cheerful podcast host (male)", null, "kitten2_mini_en"),
    )

    // Nano and Mini have different banks; Diana is not in the published Nano pack.
    val KITTEN2_NANO_VOICES = KITTEN2_VOICES.filterNot { it.id == "kitten2:en:diana" }.map { it.copy(modelType = "kitten2_nano_en") }

    val PARADEE_VOICES = listOf(
        VoiceDefinition("af_heart", "Heart", "Female", "US", null, null, SpeechModelIdentity.PARADEE_ENGLISH_ID),
        VoiceDefinition("bf_isabella", "Isabella", "Female", "UK", null, null, SpeechModelIdentity.PARADEE_ENGLISH_ID),
        VoiceDefinition("am_puck", "Puck", "Male", "US", null, null, SpeechModelIdentity.PARADEE_ENGLISH_ID),
        VoiceDefinition("bm_fable", "Fable", "Male", "UK", null, null, SpeechModelIdentity.PARADEE_ENGLISH_ID),
        VoiceDefinition("hf_alpha", "Alpha", "Female", "Hindi", null, null, SpeechModelIdentity.PARADEE_ENGLISH_ID),
        VoiceDefinition("hm_omega", "Omega", "Male", "Hindi", null, null, SpeechModelIdentity.PARADEE_ENGLISH_ID),
        VoiceDefinition("ff_siwis", "Siwis", "Female", "France", null, null, SpeechModelIdentity.PARADEE_ENGLISH_ID),
        VoiceDefinition("em_alex", "Alex", "Male", "Spanish", null, null, SpeechModelIdentity.PARADEE_ENGLISH_ID),
    )

    // Helper to get all available voices for a model
    fun getVoicesForModel(modelType: String): List<VoiceDefinition> =
        when (modelType) {
            SpeechModelIdentity.PARADEE_ENGLISH_ID -> PARADEE_VOICES
            "kitten2_mini_en" -> KITTEN2_VOICES
            "kitten2_nano_en" -> KITTEN2_NANO_VOICES
            "reverb_q8" -> listOf("de_female_standard","de_male_standard","en_female_narrator","en_female_whisper","en_male_angry","en_male_narrator_1","en_male_narrator_2","es_male_standard_1","es_male_standard_2","fr_female_standard","fr_male_standard","it_male_expressive","it_male_standard","pl_male_standard","pt_female_standard","pt_male_standard").map { p ->
                VoiceDefinition("reverb:$p",p.replace('_',' '),if("female" in p) "Female" else "Male","International",null,null,modelType)
            }
            "mithi_tiny", "mithi_edge", "mithi_flash" -> {
                val speakers = if (modelType=="mithi_tiny") listOf("satvik","charvi") else listOf("satvik","charvi","ahana","vaidehi","malini","jahnavi","anirban","nakul","vasant","siddhant")
                listOf("hi","en","bn","gu","kn","ml","mr","or","pa","ta","te").flatMap { lang -> speakers.map { spk ->
                    val label = java.util.Locale.forLanguageTag(lang).getDisplayLanguage(java.util.Locale.ENGLISH)
                    VoiceDefinition("mithi:$lang:$spk", "${spk.replaceFirstChar { it.uppercaseChar() }} · $label", if(spk in listOf("charvi","ahana","vaidehi","malini","jahnavi")) "Female" else "Male", "India",null,null,modelType)
                } }
            }
            in SpeechModelIdentity.indicModels -> listOf("Female", "Male").map { gender ->
                val lang = modelType.substringAfterLast('_')
                VoiceDefinition("indic:$lang:${gender.lowercase(java.util.Locale.ROOT)}", "${java.util.Locale.forLanguageTag(lang).getDisplayLanguage(java.util.Locale.ENGLISH)} $gender", gender, "India", null, null, modelType)
            }
            PhononLibrary.MULTI -> PhononLibrary.entries.map{VoiceDefinition(it.multiId,it.name,it.gender.replaceFirstChar(Char::uppercase),it.group,null,null,modelType)}
            PhononImport.ID -> listOf(VoiceDefinition("phonon:en:default", "Phonon Default", "Neutral", "English", null, null, modelType))
            "pocket_v1" -> {
                POCKET_VOICES + CELEBRITY_VOICES
            }

            "kokoro_v1.0" -> {
                KOKORO_VOICES
            }

            "kitten_nano" -> {
                // KittenML v0.8 aliases (config.json voice_aliases) + speed priors.
                // IDs match voices.npz entry names; display names are the official aliases.
                listOf(
                    VoiceDefinition("expr-voice-2-f", "Bella", "Female", "US", "Warm, bright", null, "kitten_nano"),
                    VoiceDefinition("expr-voice-2-m", "Jasper", "Male", "US", "Smooth, relaxed", null, "kitten_nano"),
                    VoiceDefinition("expr-voice-3-f", "Luna", "Female", "US", "Soft, airy", null, "kitten_nano"),
                    VoiceDefinition("expr-voice-3-m", "Bruno", "Male", "US", "Deep, steady", null, "kitten_nano"),
                    VoiceDefinition("expr-voice-4-f", "Rosie", "Female", "US", "Friendly, upbeat", null, "kitten_nano"),
                    VoiceDefinition("expr-voice-4-m", "Hugo", "Male", "US", "Rich, confident", null, "kitten_nano"),
                    VoiceDefinition("expr-voice-5-f", "Kiki", "Female", "US", "Lively, playful", null, "kitten_nano"),
                    VoiceDefinition("expr-voice-5-m", "Leo", "Male", "US", "Clear, neutral", null, "kitten_nano"),
                )
            }

            "supertonic" -> {
                SUPERTONIC_VOICES
            }

            else -> {
                emptyList()
            }
        }

    // Check if a voice ID requires download (celebrity voices)
    fun requiresDownload(voiceId: String): Boolean = CELEBRITY_VOICES.any { it.id == voiceId }
}
