package com.nekospeak.tts.data

import android.content.Context

class ReaderPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("nekospeak_reader", Context.MODE_PRIVATE)
    var automatic: Boolean
        get() = prefs.getBoolean("automatic", true)
        set(v) {
            prefs.edit().putBoolean("automatic", v).apply()
        }

    var smooth: Boolean
        get() = prefs.getBoolean("smooth", true)
        set(v) {
            prefs.edit().putBoolean("smooth", v).apply()
        }

    var basicFallback: Boolean
        get() = prefs.getBoolean("basic", true)
        set(v) {
            prefs.edit().putBoolean("basic", v).apply()
        }

    private fun key(lang: String) = "voice.$lang"

    fun preferred(lang: String): ReaderVoiceChoice? {
        val v = prefs.getString(key(lang), null)?.split('|', limit = 2) ?: return null
        if (v.size != 2 || !DistributionModels.allows(v[0])) return null
        if (DistributionModels.offlineOnly && !SpeechModelDefaults.acceptsVoice(v[0], v[1])) return null
        return ReaderVoiceChoice(v[0], v[1])
    }

    fun enabled(lang: String) = preferred(lang) != null && prefs.getBoolean("enabled.$lang", true)

    fun setEnabled(lang: String, value: Boolean) {
        prefs.edit().putBoolean("enabled.$lang", value).apply()
    }

    fun active(lang: String) = preferred(lang)?.takeIf { enabled(lang) }

    fun remember(model: String, voice: String) {
        val lang = ReaderVoices.voiceIdToLocale(voice).language
        if (lang.isNotEmpty())
            prefs
                .edit()
                .putString(key(lang), "$model|$voice")
                .putBoolean("enabled.$lang", true)
                .apply()
    }

    fun languages() =
        prefs.all.keys.filter { it.startsWith("voice.") }.map { it.removePrefix("voice.") }
            .filter { !DistributionModels.offlineOnly || preferred(it) != null }.sorted()

    fun forget(lang: String) {
        prefs.edit().remove(key(lang)).remove("enabled.$lang").apply()
    }
}
