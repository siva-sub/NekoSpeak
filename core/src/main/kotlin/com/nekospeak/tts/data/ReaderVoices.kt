package com.nekospeak.tts.data

import java.util.Locale

/** Android readers query advertised locales before the selected engine has finished loading. */
object ReaderVoices {
    val supportedLanguages =
        listOf(
            // English variants
            Locale.US,
            Locale.UK,
            Locale("en", "AU"),
            Locale("en", "IN"),
            Locale("en", "SG"),
            Locale("en", "CA"),
            Locale("en", "PH"),
            Locale("en", "NZ"),
            Locale("en", "ZA"),
            Locale("en", "IE"),
            Locale("en", "NG"),
            // Western European
            Locale("de", "DE"), // German
            Locale("fr", "FR"), // French
            Locale("es", "ES"), // Spanish
            Locale("it", "IT"), // Italian
            Locale("pt", "BR"), // Portuguese (Brazil)
            Locale("pt", "PT"), // Portuguese (Portugal)
            Locale("nl", "NL"), // Dutch
            Locale("sv", "SE"), // Swedish
            Locale("da", "DK"), // Danish — Supertonic
            Locale("fi", "FI"), // Finnish
            Locale("el", "GR"), // Greek
            // Central/Eastern European — Supertonic
            Locale("cs", "CZ"), // Czech
            Locale("pl", "PL"), // Polish
            Locale("hu", "HU"), // Hungarian
            Locale("ro", "RO"), // Romanian — Supertonic
            Locale("sk", "SK"), // Slovak — Supertonic
            Locale("sl", "SI"), // Slovenian — Supertonic
            Locale("hr", "HR"), // Croatian — Supertonic
            Locale("bg", "BG"), // Bulgarian — Supertonic
            // Baltic — Supertonic
            Locale("lt", "LT"), // Lithuanian — Supertonic
            Locale("lv", "LV"), // Latvian — Supertonic
            Locale("et", "EE"), // Estonian — Supertonic
            // Slavic / Eurasian
            Locale("ru", "RU"), // Russian
            Locale("uk", "UA"), // Ukrainian — Supertonic
            Locale("tr", "TR"), // Turkish
            // Asian
            Locale("zh", "CN"), // Chinese (Mandarin)
            Locale("ja", "JP"), // Japanese
            Locale("ko", "KR"), // Korean
            Locale("vi", "VN"), // Vietnamese
            Locale("hi", "IN"), // Hindi
            Locale("id", "ID"), // Indonesian — Supertonic
            // Middle East / South Asia
            Locale("ar", "SA"), // Arabic
            Locale("fa", "IR"), // Persian (Farsi) — MOSS
            // Other
            Locale("ta", "IN"), // Tamil (Piper Valluvar)
        )

    fun voiceIdToLocale(voiceId: String): Locale =
        when {
            voiceId.startsWith("phmulti:") -> Locale.forLanguageTag(voiceId.substringAfter(':').substringBefore(':'))
            voiceId.startsWith("reverb:") -> Locale.forLanguageTag(when(voiceId.substringAfter(':').substringBefore('_')) { "de"->"de-DE"; "es"->"es-ES"; "fr"->"fr-FR"; "it"->"it-IT"; "pl"->"pl-PL"; "pt"->"pt-PT";else->"en-US" })
            voiceId.startsWith("indic:") || voiceId.startsWith("mithi:") -> Locale.forLanguageTag(voiceId.substringAfter(':').substringBefore(':') + "-IN")
            // Kokoro voices by prefix
            voiceId.startsWith("af_") || voiceId.startsWith("am_") -> {
                Locale.US
            }

            voiceId.startsWith("bf_") || voiceId.startsWith("bm_") -> {
                Locale.UK
            }

            voiceId.startsWith("ff_") || voiceId.startsWith("fm_") -> {
                Locale("fr", "FR")
            }

            voiceId.startsWith("hf_") || voiceId.startsWith("hm_") -> {
                Locale("hi", "IN")
            }

            voiceId.startsWith("jf_") || voiceId.startsWith("jm_") -> {
                Locale("ja", "JP")
            }

            voiceId.startsWith("zf_") -> {
                Locale("zh", "CN")
            }

            voiceId.startsWith("kf_") || voiceId.startsWith("km_") -> {
                Locale("ko", "KR")
            }

            voiceId.startsWith("kitten2:en:") || voiceId.startsWith("phonon:en:") || voiceId.startsWith("expr-voice-") -> Locale.US
            voiceId.startsWith("em_") || voiceId.startsWith("ef_") -> Locale.forLanguageTag("es-ES")
            voiceId.startsWith("if_") || voiceId.startsWith("im_") -> Locale.forLanguageTag("it-IT")
            voiceId.startsWith("pf_") || voiceId.startsWith("pm_") -> Locale.forLanguageTag("pt-BR")
            voiceId.startsWith("zm_") -> Locale.forLanguageTag("zh-CN")

            voiceId.startsWith("vf_") || voiceId.startsWith("vm_") -> Locale.forLanguageTag("vi-VN")

            // Pocket voices
            voiceId in listOf("alba", "marius", "javert", "jean", "fantine", "cosette", "eponine", "azelma") -> {
                Locale.US
            }

            voiceId.startsWith("cloned_") || voiceId.startsWith("celebrity_") -> {
                Locale.US
            }

            // Supertonic voices (supertonic_M1 .. supertonic_F5): multilingual, default to en-US.
            voiceId.startsWith("supertonic_") -> {
                SupertonicLocales.locale(voiceId)
            }

            // MOSS-TTS-Nano default voice: multilingual.
            voiceId == "default" -> {
                Locale.US
            }

            // Piper voices: parse language code from ID (e.g. "en_US-amy-low")
            else -> {
                val langCode = voiceId.substringBefore("-").substringBefore("_")
                val countryCode = voiceId.substringAfter("_", "").substringBefore("-")
                try {
                    if (countryCode.isNotEmpty()) {
                        Locale(langCode, countryCode)
                    } else {
                        Locale(langCode)
                    }
                } catch (e: Exception) {
                    Locale.US
                }
            }
        }

    fun voiceIdToLanguageTag(voiceId: String): String =
        when {
            voiceId.startsWith("phmulti:") || voiceId.startsWith("reverb:") -> voiceIdToLocale(voiceId).toLanguageTag()
            voiceId.startsWith("indic:") || voiceId.startsWith("mithi:") -> voiceIdToLocale(voiceId).toLanguageTag()
            voiceId.startsWith("kitten2:en:") || voiceId.startsWith("phonon:en:") || voiceId.startsWith("expr-voice-") -> "en-us"
            listOf("em_","ef_","if_","im_","pf_","pm_","zm_").any(voiceId::startsWith) -> voiceIdToLocale(voiceId).toLanguageTag().lowercase(Locale.ROOT)
            voiceId.startsWith("af_") || voiceId.startsWith("am_") -> {
                "en-us"
            }

            voiceId.startsWith("bf_") || voiceId.startsWith("bm_") -> {
                "en-gb"
            }

            voiceId.startsWith("ff_") || voiceId.startsWith("fm_") -> {
                "fr-fr"
            }

            voiceId.startsWith("hf_") || voiceId.startsWith("hm_") -> {
                "hi-in"
            }

            voiceId.startsWith("jf_") || voiceId.startsWith("jm_") -> {
                "ja-jp"
            }

            voiceId.startsWith("zf_") -> {
                "zh-cn"
            }

            voiceId.startsWith("kf_") || voiceId.startsWith("km_") -> {
                "ko-kr"
            }

            voiceId.startsWith("vf_") || voiceId.startsWith("vm_") -> {
                "vi-vn"
            }

            voiceId in listOf("alba", "marius", "javert", "jean", "fantine", "cosette", "eponine", "azelma") -> {
                "en-us"
            }

            voiceId.startsWith("cloned_") || voiceId.startsWith("celebrity_") -> {
                "en-us"
            }

            voiceId.startsWith("supertonic_") -> {
                SupertonicLocales.locale(voiceId).toLanguageTag().lowercase(Locale.ROOT)
            }

            voiceId == "default" -> {
                "en-us"
            }

            else -> {
                val langCode = voiceId.substringBefore("-").substringBefore("_")
                val countryCode = voiceId.substringAfter("_", "").substringBefore("-")
                if (countryCode.isNotEmpty()) {
                    "$langCode-$countryCode".lowercase(Locale.US)
                } else {
                    langCode.lowercase(Locale.US)
                }
            }
        }

    fun normalizeLanguage(language: String): String {
        val lang = language.trim().lowercase(Locale.US).replace('_', '-')
        return when (lang) {
            "en", "a", "en-us" -> "en-us"
            "b", "en-gb" -> "en-gb"
            "ja", "ja-jp" -> "ja"
            "zh", "zh-cn", "zh-hans", "cmn" -> "zh"
            "zh-tw", "zh-hant" -> "zh-yue"
            "ko", "ko-kr" -> "ko"
            "vi", "vi-vn" -> "vi"
            "he", "he-il", "iw" -> "he"
            else -> lang
        }
    }

    fun defaultVoice(language: String?, country: String?, voices: List<String>, saved: String): String {
        fun matchesLanguage(locale: Locale) = locale.language.equals(language, true) ||
            runCatching { locale.isO3Language.equals(language, true) }.getOrDefault(false)
        fun matchesCountry(locale: Locale) = locale.country.equals(country, true) ||
            runCatching { locale.isO3Country.equals(country, true) }.getOrDefault(false)
        // The framework uses ISO3 (eng/GBR); callers can also supply ISO2. Prefer the user’s
        // saved speaker when it satisfies the requested locale, including a regional fallback.
        val matching = voices.filter { matchesLanguage(voiceIdToLocale(it)) }
        val exact = matching.filter { matchesCountry(voiceIdToLocale(it)) }
        return saved.takeIf { it in exact } ?: exact.firstOrNull()
            ?: saved.takeIf { it in matching } ?: matching.firstOrNull()
            ?: saved.takeIf { it in voices } ?: voices.firstOrNull() ?: "af_heart"
    }
}
