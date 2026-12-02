package com.nekospeak.tts.service

import com.google.android.gms.tasks.Tasks
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import java.util.concurrent.TimeUnit

internal class BundledLanguageIdentifier {
    private val client = lazy {
        LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.35f).build(),
        )
    }

    fun predict(text: String): Pair<String, Float>? =
        Tasks.await(client.value.identifyPossibleLanguages(text), 2500, TimeUnit.MILLISECONDS)
            .maxByOrNull { it.confidence }?.let { it.languageTag to it.confidence }

    fun close() {
        if (client.isInitialized()) client.value.close()
    }
}
