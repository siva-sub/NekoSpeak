package com.nekospeak.tts.engine.misaki

import android.content.Context
import android.icu.text.Transliterator
import android.util.Log

class AndroidG2pResources(private val context: Context) : G2pResources {
    override val filesDir get() = context.filesDir
    override fun open(path: String) = context.assets.open(path)
    override fun log(level: String, tag: String, message: String, cause: Throwable?) {
        when (level.lowercase()) {
            "e", "error" -> Log.e(tag, message, cause)
            "w", "warn" -> Log.w(tag, message, cause)
            "i", "info" -> Log.i(tag, message, cause)
            else -> Log.d(tag, message, cause)
        }
    }
}

/** Keep ICU initialization scoped like the original Chinese frontend; never load it for other locales. */
fun traditionalToSimplified(): (String) -> String =
    Transliterator.getInstance("Traditional-Simplified")::transliterate
