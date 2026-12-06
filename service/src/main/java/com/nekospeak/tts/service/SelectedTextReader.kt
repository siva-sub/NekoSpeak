package com.nekospeak.tts.service

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.nekospeak.tts.data.*
import java.util.concurrent.TimeUnit

/** No text, model, language or preference is sent to a server or written to user settings. */
internal class SelectedTextReader(private val context: Context) {
    private val identifier = lazy {
        LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.35f).build(),
        )
    }

    fun close() {
        if (identifier.isInitialized()) identifier.value.close()
    }

    private fun evidence(text: String): Pair<String?, Float> {
        val limit = if (text.length > 1000 && text[999].isHighSurrogate()) 999 else 1000
        val sample = text.take(limit)
        val scripts = SelectionScript.candidates(sample)
        if (scripts.size == 1) return scripts.first() to 1f
        var tag: String? = null
        var score = 0f
        if (scripts.size > 1 && sample.count(Char::isLetter) >= 3) {
            if (android.os.Build.VERSION.SDK_INT >= 29)
                runCatching {
                    val manager =
                        context.getSystemService(
                            android.view.textclassifier.TextClassificationManager::class.java,
                        )
                    val prediction =
                        manager
                            ?.textClassifier
                            ?.detectLanguage(
                                android.view.textclassifier.TextLanguage.Request.Builder(sample)
                                    .build(),
                            )
                    if (prediction != null && prediction.localeHypothesisCount > 0) {
                        val best = prediction.getLocale(0)
                        tag = best.language
                        score = prediction.getConfidenceScore(best)
                    }
                }
                    .onFailure {
                        android.util.Log.w(
                            "NekoReaderLanguage",
                            "Platform identifier unavailable",
                            it,
                        )
                    }
            // These closely related languages benefit from an independent second opinion.
            val closeFamilies = listOf(setOf("bs", "hr", "sr"), setOf("id", "ms"))
            val family = closeFamilies.firstOrNull { tag in it }
            if (score < 0.65f || SelectionScript.normalize(tag) !in scripts || family != null)
                runCatching {
                    val best =
                        Tasks.await(
                                identifier.value.identifyPossibleLanguages(sample),
                                2500,
                                TimeUnit.MILLISECONDS,
                            )
                            .maxByOrNull { it.confidence }
                    if (
                        best != null &&
                            SelectionScript.normalize(best.languageTag) in scripts &&
                            (best.confidence >= score ||
                                SelectionScript.normalize(tag) !in scripts ||
                                (family != null &&
                                    best.languageTag in family &&
                                    best.confidence >= 0.65f))
                    ) {
                        tag = best.languageTag
                        score = best.confidence
                    }
                }
                    .onFailure {
                        android.util.Log.w(
                            "NekoReaderLanguage",
                            "Bundled identifier unavailable",
                            it,
                        )
                    }
        }
        return tag to score
    }

    fun runs(text: String): List<ReaderRun> {
        val cache = mutableMapOf<String, Pair<String?, Float>>()
        return ReaderScriptRuns.split(text).flatMap { r ->
            ReaderClauseRuns.refine(text, r) { s -> cache.getOrPut(s) { evidence(s) } }
        }
    }

    fun language(text: String, requested: String?, savedVoice: String): String? {
        val (tag, score) = evidence(text)
        return SelectionScript.choose(
            SelectionScript.candidates(text),
            tag,
            score,
            requested,
            ReaderVoices.voiceIdToLocale(savedVoice).language,
        )
    }

    val preferences = ReaderPreferences(context)
    private val inventory = ReaderModelInventory(context)

    fun choices(
        lang: String,
        selected: String,
        requestedVoice: String?,
        saved: String,
        live: List<String>,
        preceding: ReaderVoiceChoice? = null,
    ): Sequence<ReaderVoiceChoice> {
        val pin = preferences.active(lang)
        val anchor = (preceding ?: ReaderVoiceChoice(selected, saved)).takeIf { preferences.smooth }
        val banks =
            inventory.banks(
                selected,
                pin?.model,
                live,
                preceding?.model?.takeIf {
                    anchor != null && ReaderVoiceAffinity.speaker(preceding) != null
                },
            )
        return BlindReaderPolicy.choices(
            lang,
            pin,
            requestedVoice?.takeUnless { preceding != null && anchor != null },
            if (preceding != null && anchor != null) preceding.voice else saved,
            if (anchor != null) banks.map { ReaderVoiceAffinity.ranked(anchor, it) } else banks,
        ) {
            ReaderVoices.voiceIdToLocale(it).language
        }
    }
}
