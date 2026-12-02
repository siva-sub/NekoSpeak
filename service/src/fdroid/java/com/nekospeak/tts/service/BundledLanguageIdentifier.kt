package com.nekospeak.tts.service

/** The F-Droid build uses script detection and Android’s language classifier only. */
internal class BundledLanguageIdentifier {
    @Suppress("UNUSED_PARAMETER")
    fun predict(text: String): Pair<String, Float>? = null
    fun close() = Unit
}
