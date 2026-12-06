/*
 * Adapted from Google AI Edge MatchaG2P (Apache-2.0),
 * litert-samples@bf92263bf81487ddeaf2d3ef5cc6d6caa9973f14.
 * Uses downloaded sidecars, Locale.ROOT, existing number conversion and explicit
 * rejection of unsupported input instead of silently dropping text/OOV endings.
 */
package com.nekospeak.tts.engine.matcha

import com.google.gson.JsonParser
import com.nekospeak.tts.engine.litert.LiteRtFloatGraph
import com.nekospeak.tts.engine.misaki.Num2Words
import java.io.File
import java.util.Locale
import java.util.zip.GZIPInputStream

internal class MatchaFrontend(
    dir: File,
    private val graph: LiteRtFloatGraph,
) {
    private val symbols =
        File(dir, "config.json").reader().use { reader ->
            val config = JsonParser.parseReader(reader).asJsonObject
            require(config["sample_rate"].asInt == 22050 && config["MAX_TEXT"].asInt == 256 && config["MAX_MEL"].asInt == 512)
            config.getAsJsonArray("symbols").mapIndexed { index, value -> value.asString.single() to index }.toMap()
        }
    val spaceId: Int = symbols.getValue(' ')
    private val meta = File(dir, "g2p_meta.json").reader().use { JsonParser.parseReader(it).asJsonObject }
    private val chars = meta.getAsJsonObject("char2idx").entrySet().associate { it.key to it.value.asInt }
    private val phones = meta.getAsJsonObject("idx2ph").entrySet().associate { it.key.toInt() to it.value.asString }
    private val special = meta.getAsJsonArray("special").map { it.asString }.toSet()
    private val repeats = meta["char_repeats"].asInt
    private val maxTokens = meta["MAXT"].asInt
    private val numPhones = meta["n_phonemes"].asInt
    private val dictionary = HashMap<String, String>(300_000)

    init {
        require(repeats > 0 && maxTokens == 96 && numPhones == 64)
        GZIPInputStream(File(dir, "g2p_dict.txt.gz").inputStream()).bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { line ->
                val tab = line.indexOf('\t')
                if (tab > 0) dictionary[line.substring(0, tab)] = line.substring(tab + 1)
            }
        }
        require(dictionary.isNotEmpty()) { "Empty Matcha pronunciation dictionary" }
    }

    fun phonemize(
        text: String,
        checkCancelled: () -> Unit,
    ): IntArray {
        val normalized = text.replace('’', '\'')
        val ipa = StringBuilder()

        fun append(word: String) {
            checkCancelled()
            val lower = word.lowercase(Locale.ROOT)
            val value = dictionary[lower] ?: phonemizeWord(lower)
            check(value.isNotBlank()) { "No Matcha pronunciation for '$word'" }
            if (ipa.isNotEmpty()) ipa.append(' ')
            ipa.append(value)
        }
        var end = 0
        for (match in TOKENS.findAll(normalized)) {
            require(normalized.substring(end, match.range.first).isBlank()) { "Unsupported Matcha input near position $end" }
            val token = match.value
            when {
                token[0].isDigit() -> {
                    val parts = token.replace(",", "").split('.', limit = 2)
                    val integer = parts[0].toLongOrNull()
                    if (integer == null) {
                        parts[0].forEach { append(Num2Words.convert(it.digitToInt())) }
                    } else {
                        Num2Words
                            .convert(integer)
                            .split(' ')
                            .filter { it.isNotBlank() }
                            .forEach { append(it) }
                    }
                    if (parts.size == 2) {
                        append("point")
                        parts[1].forEach { append(Num2Words.convert(it.digitToInt())) }
                    }
                }

                token.length > 1 && token.all { it in 'A'..'Z' } -> {
                    if (ipa.isNotEmpty()) ipa.append(' ')
                    token.forEach { ipa.append(LETTER_IPA[it - 'A']) }
                }

                token[0].isLetter() -> {
                    append(token)
                }

                else -> {
                    ipa.append(token)
                }
            }
            end = match.range.last + 1
        }
        require(normalized.substring(end).isBlank()) { "Unsupported Matcha input near position $end" }
        return ipa.map { ch -> symbols[ch] ?: error("Matcha phoneme not in symbol table: U+${ch.code.toString(16)}") }.toIntArray()
    }

    private fun phonemizeWord(word: String): String {
        require(word.length * repeats + 2 <= maxTokens) { "Matcha OOV word exceeds neural G2P bucket: $word" }
        val ids = FloatArray(maxTokens)
        var length = 0
        ids[length++] = meta["start"].asInt.toFloat()
        for (ch in word) {
            val id = chars[ch.toString()] ?: error("Unsupported G2P character: $ch")
            repeat(repeats) { ids[length++] = id.toFloat() }
        }
        ids[length++] = meta["end"].asInt.toFloat()
        val logits = graph.run(ids).single()
        check(logits.size == maxTokens * numPhones && logits.all { it.isFinite() })
        val result = StringBuilder()
        var previous = -1
        for (t in 0 until length) {
            var best = 0
            for (k in 1 until numPhones) if (logits[t * numPhones + k] > logits[t * numPhones + best]) best = k
            if (best == previous) continue
            previous = best
            val phone = phones.getValue(best)
            if (best != 0 && phone !in special) result.append(phone.replace("-", ""))
        }
        return result.toString()
    }

    companion object {
        private val TOKENS = Regex("[A-Za-z]+(?:'[A-Za-z]+)*|\\d[\\d,]*(?:\\.\\d+)?|[.,!?;:—…\\\"«»“”]")
        private val LETTER_IPA =
            arrayOf(
                "ˈeɪ",
                "bˈiː",
                "sˈiː",
                "dˈiː",
                "ˈiː",
                "ˈɛf",
                "dʒˈiː",
                "ˈeɪtʃ",
                "ˈaɪ",
                "dʒˈeɪ",
                "kˈeɪ",
                "ˈɛl",
                "ˈɛm",
                "ˈɛn",
                "ˈoʊ",
                "pˈiː",
                "kjˈuː",
                "ˈɑːɹ",
                "ˈɛs",
                "tˈiː",
                "jˈuː",
                "vˈiː",
                "dˈʌbəljˌuː",
                "ˈɛks",
                "wˈaɪ",
                "zˈiː",
            )
    }
}
