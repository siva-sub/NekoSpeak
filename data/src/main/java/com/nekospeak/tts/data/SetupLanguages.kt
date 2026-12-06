package com.nekospeak.tts.data

import java.util.Locale

data class SetupChoice(val modelId: String, val voiceId: String)

/** Starter choices are executable voice identities, not model-card language labels. */
object SetupLanguages {
    private val indic = SpeechModelIdentity.indicModels.map { it.substringAfterLast('_') }.toSet()
    private val kokoro =
        mapOf(
            "en" to "af_heart",
            "hi" to "hf_alpha",
            "es" to "em_alex",
            "fr" to "ff_siwis",
            "it" to "if_sara",
            "pt" to "pf_dora",
            "ja" to "jf_alpha",
            "zh" to "zf_xiaobei",
        )
    private val reverb =
        mapOf(
            "en" to "en_female_narrator",
            "de" to "de_female_standard",
            "es" to "es_male_standard_1",
            "fr" to "fr_female_standard",
            "it" to "it_male_standard",
            "pl" to "pl_male_standard",
            "pt" to "pt_female_standard",
        )
    val codes = if (DistributionModels.offlineOnly)
        VoiceDefinitions.PARADEE_VOICES.map { ReaderVoices.voiceIdToLocale(it.id).language }.distinct()
    else (listOf("en") + indic.sorted() + kokoro.keys + SupertonicLocales.languages + reverb.keys)
            .distinct()

    fun choices(language: String): List<SetupChoice> {
        val raw = language.trim().replace('_', '-').substringBefore('-').lowercase(Locale.ROOT)
        val lang =
            codes.firstOrNull { it == raw || Locale.forLanguageTag(it).isO3Language == raw }
                ?: return emptyList()
        return buildList {
            fun offer(model: String, voice: String) {
                if (DistributionModels.allows(model)) add(SetupChoice(model, voice))
            }
            if (lang == "en") offer(EngineSelection.BUNDLED_PIPER, "en_US-amy-low")
            if (lang in indic && lang != "en") offer("indic_tiny_$lang", "indic:$lang:female")
            VoiceDefinitions.PARADEE_VOICES.firstOrNull {
                    ReaderVoices.voiceIdToLocale(it.id).language == lang
                }
                ?.let { offer(SpeechModelIdentity.PARADEE_ENGLISH_ID, it.id) }
            if (lang in indic && lang != "as") {
                for (id in listOf("mithi_tiny", "mithi_edge", "mithi_flash")) offer(
                    id,
                    "mithi:$lang:charvi",
                )
            }
            kokoro[lang]?.let { offer("kokoro_v1.0", it) }
            if (lang in SupertonicLocales.languages)
                offer("supertonic", SupertonicLocales.voice("supertonic_M1", lang))
            if (lang == "en") {
                offer("kitten2_nano_en", "kitten2:en:eleanor")
                offer("kitten2_mini_en", "kitten2:en:eleanor")
                offer("pocket_v1", "alba")
                offer("indic_tiny_en", "indic:en:female")
                offer(PhononImport.ID, "phonon:en:default")
            }
            PhononLibrary.starters.firstOrNull{it.language==lang}?.let{offer(PhononLibrary.MULTI,it.multiId)}
            reverb[lang]?.let { offer("reverb_q8", "reverb:$it") }
        }
    }
}
