package com.nekospeak.tts.engine.misaki

import com.google.gson.JsonParser
import java.util.regex.Pattern

class ViTextNormalizer(private val resources: G2pResources) {
    companion object {
        private const val TAG = "ViTextNormalizer"
    }

    private var loaded = false
    private val acronyms = mutableMapOf<String, String>()
    private val symbols = mutableMapOf<String, String>()
    private val teencode = mutableMapOf<String, String>()
    private val abbreviations = mutableMapOf<String, String>()
    private val measurements = mutableMapOf<String, String>()
    private val currencies = mutableMapOf<String, String>()
    private val letters = mutableMapOf<String, String>()
    private val tokenPattern = Pattern.compile("\\p{L}+(?:_\\p{L}+)*|\\d+|[^\\p{L}\\d\\s]")
    private val datePattern = Regex("(\\d{1,2})[/.\\-](\\d{1,2})[/.\\-](\\d{2,4})")
    private val timePattern = Regex("(\\d{1,2})[:h](\\d{1,2})(?:[:m](\\d{1,2}))?")
    private val phonePattern = Regex("((\\+84|84|0|0084)(3|5|7|8|9)[0-9]{8})")
    private val rangePattern = Regex("(\\d+)[ ]?[-~][ ]?(\\d+)")
    private val multiplyPattern = Regex("(\\d+)[ ]?[xX][ ]?(\\d+)")

    fun load() {
        if (loaded) return
        acronyms.putAll(loadFirstJsonMap("misaki/data/vi_acronyms.json", "misaki/vi_acronyms.json"))
        symbols.putAll(loadFirstJsonMap("misaki/data/vi_symbols.json", "misaki/vi_symbols.json"))
        teencode.putAll(loadFirstJsonMap("misaki/data/vi_teencode.json", "misaki/vi_teencode.json"))
        abbreviations.putAll(loadJsonMap("misaki/vi_cleaner/abbreviations.json"))
        measurements.putAll(loadJsonMap("misaki/vi_cleaner/measurements.json"))
        currencies.putAll(loadJsonMap("misaki/vi_cleaner/currencies.json"))
        letters.putAll(loadJsonMap("misaki/vi_cleaner/letters.json"))
        loaded = true
        resources.log("info", TAG, "Loaded VI data maps: acronyms=${acronyms.size}, symbols=${symbols.size}, teencode=${teencode.size}, abbr=${abbreviations.size}, measure=${measurements.size}, currencies=${currencies.size}, letters=${letters.size}")
    }

    fun normalize(text: String): String {
        if (!loaded || text.isBlank()) return text

        var out = text.replace(Regex("\\s+"), " ").trim()

        out = normalizeAbbreviations(out)
        out = normalizeRoman(out)
        out = normalizeAcronyms(out)
        out = normalizeDateTime(out)
        out = normalizeMeasurements(out)
        out = normalizeCurrencies(out)
        out = normalizeNumbers(out)
        out = normalizeLetters(out)
        out = out.replace("/", " trên ")
        out = Regex("([^\\s])-([^\\s])").replace(out, "$1 $2")

        for ((k, v) in symbols) {
            if (k.isNotBlank() && !currencies.containsKey(k)) {
                out = out.replace(k, " $v ")
            }
        }

        val tokens = mutableListOf<String>()
        val matcher = tokenPattern.matcher(out)
        while (matcher.find()) {
            val token = matcher.group() ?: continue
            tokens += token
        }

        val normalized = tokens

        return normalized.joinToString(" ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .replace(Regex("\\b(\\p{L}+)\\s+\\.(?=\\s|$)"), "$1.")
            .replace("tháng bốn", "tháng tư")
            .lowercase()
    }

    private fun normalizeAbbreviations(text: String): String {
        var out = text
            .replace("%", " phần trăm ")
            .replace("&", " và ")
            .replace("@", " a còng ")
            .replace("+", " cộng ")
            .replace("//", " xuyệt ")
        for ((k, v) in abbreviations) {
            out = out.replace(Regex("\\b${Regex.escape(k)}\\b", RegexOption.IGNORE_CASE), v)
        }
        return out
    }

    private fun normalizeRoman(text: String): String {
        val roman = mapOf("IV" to "bốn", "III" to "ba", "II" to "hai", "I" to "một")
        var out = text
        for ((k, v) in roman) {
            out = out.replace(Regex("\\b$k\\b"), v)
        }
        return out
    }

    private fun normalizeAcronyms(text: String): String {
        var out = text
        for ((k, v) in acronyms) {
            out = out.replace(Regex("\\b${Regex.escape(k)}\\b", RegexOption.IGNORE_CASE), v)
        }
        out = out.replace(Regex("(?<=\\p{L})\\.(?=\\p{L})"), " ")
        out = out.replace(Regex("(?<=\\p{L})\\.(?=\\d)"), " ")
        out = out.replace(Regex("(?<=\\d)\\.(?=\\p{L})"), " ")
        return out
    }

    private fun normalizeDateTime(text: String): String {
        var out = text
        out = datePattern.replace(out) { m ->
            val d = ViNumberUtils.n2w(m.groupValues[1])
            val mm = ViNumberUtils.n2w(m.groupValues[2])
            val yearRaw = m.groupValues[3]
            val y = if (yearRaw.length == 4 && yearRaw.startsWith("20") && yearRaw[2] != '0') {
                "hai nghìn không trăm " + ViNumberUtils.n2w(yearRaw.substring(2))
            } else {
                ViNumberUtils.n2w(yearRaw)
            }
            "ngày $d tháng $mm năm $y"
        }
        out = timePattern.replace(out) { m ->
            val h = ViNumberUtils.n2w(m.groupValues[1])
            val mi = ViNumberUtils.n2w(m.groupValues[2])
            val sec = m.groupValues.getOrNull(3).orEmpty()
            if (sec.isNotBlank()) {
                val s = ViNumberUtils.n2w(sec)
                "$h giờ $mi phút $s giây"
            } else {
                "$h giờ $mi phút"
            }
        }
        return out
    }

    private fun normalizeMeasurements(text: String): String {
        var out = text
        for ((k, v) in measurements) {
            out = out.replace(Regex("(\\d)${Regex.escape(k)}\\b", RegexOption.IGNORE_CASE), "$1 $v")
        }
        return out
    }

    private fun normalizeCurrencies(text: String): String {
        var out = text
        for ((k, v) in currencies) {
            val escaped = Regex.escape(k)
            val pattern = when {
                k.length == 1 && k[0].isLetter() -> Regex("(?<=\\d)\\s*$escaped\\b", RegexOption.IGNORE_CASE)
                k.all { it.isLetter() } -> Regex("\\b$escaped\\b", RegexOption.IGNORE_CASE)
                else -> Regex(escaped, RegexOption.IGNORE_CASE)
            }
            out = out.replace(pattern, " $v ")
        }
        return out
    }

    private fun normalizeNumbers(text: String): String {
        var out = text
        out = multiplyPattern.replace(out) { m -> ViNumberUtils.n2w(m.groupValues[1]) + " nhân " + ViNumberUtils.n2w(m.groupValues[2]) }
        out = rangePattern.replace(out) { m ->
            val left = m.groupValues[1]
            val right = m.groupValues[2]
            if (left.startsWith("0") && right.length >= 6) {
                "$left - $right"
            } else {
                ViNumberUtils.n2w(left) + " đến " + ViNumberUtils.n2w(right)
            }
        }
        out = phonePattern.replace(out) { m -> ViNumberUtils.n2wSingle(m.groupValues[1]) }
        out = Regex("(?<!\\p{L})(-?\\d+)(?!\\p{L})").replace(out) { m -> ViNumberUtils.n2w(m.groupValues[1]) }
        return out
    }

    private fun normalizeLetters(text: String): String {
        var out = text
        for ((k, v) in letters) {
            out = out.replace(Regex("\\b${Regex.escape(k)}\\b", RegexOption.IGNORE_CASE), v)
        }
        return out
    }

    private fun loadJsonMap(assetPath: String): Map<String, String> {
        return try {
            val json = resources.open(assetPath).bufferedReader().use { it.readText() }
            buildMap {
                for ((key, item) in JsonParser.parseString(json).asJsonObject.entrySet()) {
                    val value = if (item.isJsonPrimitive) item.asString else item.toString()
                    if (value.isNotBlank()) put(key, value)
                }
            }
        } catch (e: Exception) {
            resources.log("warn", TAG, "Failed loading $assetPath", e)
            emptyMap()
        }
    }

    private fun loadFirstJsonMap(vararg assetPaths: String): Map<String, String> {
        for (path in assetPaths) {
            val m = loadJsonMap(path)
            if (m.isNotEmpty()) return m
        }
        return emptyMap()
    }
}
