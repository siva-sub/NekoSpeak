package com.nekospeak.tts.i18n

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Lightweight UI language controller. English is the source language; Russian is looked up from
 * [RussianStrings]. Unknown strings fall through unchanged.
 */
object Localizer {
    private const val PREFS = "nekospeak_ui"
    private const val KEY_LANGUAGE = "app_language"
    const val SYSTEM = "system"
    const val RUSSIAN = "ru"
    const val ENGLISH = "en"

    private var prefs: SharedPreferences? = null

    /** Resolved UI language ("ru" or "en"). Observed by Compose text. */
    var language: String by mutableStateOf(defaultLanguage())
        private set

    /** Selected mode ("system", "ru" or "en"). */
    var selection: String by mutableStateOf(SYSTEM)
        private set

    private fun defaultLanguage(): String =
        if (Locale.getDefault().language == "ru") RUSSIAN else ENGLISH

    private fun resolve(choice: String): String =
        when (choice) {
            RUSSIAN -> RUSSIAN
            ENGLISH -> ENGLISH
            else -> defaultLanguage()
        }

    fun initialize(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        val saved = p.getString(KEY_LANGUAGE, SYSTEM) ?: SYSTEM
        selection = saved
        language = resolve(saved)
    }

    fun setLanguage(context: Context, choice: String) {
        val p = prefs ?: context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .also { prefs = it }
        p.edit().putString(KEY_LANGUAGE, choice).apply()
        selection = choice
        language = resolve(choice)
    }

    fun tr(text: String): String =
        if (language == RUSSIAN) RussianStrings.translate(text) else text
}

/** Shorthand used by non-composable code (snackbars, toasts). */
fun tr(text: String): String = Localizer.tr(text)
