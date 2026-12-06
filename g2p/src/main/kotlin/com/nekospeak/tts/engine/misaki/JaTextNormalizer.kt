package com.nekospeak.tts.engine.misaki

import java.text.Normalizer

class JaTextNormalizer(private val context: G2pResources) {
    companion object {
        private const val TAG = "JaTextNormalizer"
    }

    private var loaded = false
    private var dictionary: Set<String> = emptySet()

    fun load() {
        if (loaded) return
        dictionary = try {
            openJaWords().bufferedReader().useLines { lines ->
                lines.map { it.trim() }
                    .filter { it.isNotBlank() }
                    .toSet()
            }
        } catch (e: Exception) {
            context.log("warn", TAG, "Failed loading ja_words.txt", e)
            emptySet()
        }
        loaded = true
        context.log("info", TAG, "Loaded JA dictionary entries=${dictionary.size}")
    }

    private fun openJaWords() = try {
        context.open("misaki/data/ja_words.txt")
    } catch (_: Exception) {
        context.open("misaki/ja_words.txt")
    }

    fun normalize(text: String): String {
        if (text.isBlank()) return text
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
        if (!loaded || dictionary.isEmpty()) {
            return normalized
        }

        // Soft normalization using dictionary-backed punctuation spacing.
        return normalized
            .replace("、", " 、 ")
            .replace("。", " 。 ")
            .replace("！", " ！ ")
            .replace("？", " ？ ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
