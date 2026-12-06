package com.nekospeak.tts.data

import java.util.Locale

/**
 * Each multilingual style needs a language in its Android voice identity. Preserve legacy English
 * IDs.
 */
object SupertonicLocales {
    private val tags =
        "en-US ko-KR ja-JP ar-SA bg-BG cs-CZ da-DK de-DE el-GR es-ES et-EE fi-FI fr-FR hi-IN hr-HR hu-HU id-ID it-IT lt-LT lv-LV nl-NL pl-PL pt-PT ro-RO ru-RU sk-SK sl-SI sv-SE tr-TR uk-UA vi-VN"
            .split(" ")
            .associateBy { it.substringBefore('-') }
    val languages: Set<String>
        get() = tags.keys

    fun voice(base: String, lang: String) = if (lang == "en") base else "$base@$lang"

    fun locale(voice: String): Locale =
        Locale.forLanguageTag(tags[voice.substringAfter('@', "en")] ?: "en-US")

    fun aliases(base: String) = languages.map { voice(base, it) }
}
