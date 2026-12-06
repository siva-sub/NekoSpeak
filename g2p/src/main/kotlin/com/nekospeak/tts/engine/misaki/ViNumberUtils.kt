package com.nekospeak.tts.engine.misaki

internal object ViNumberUtils {
    private val units = mapOf(
        '0' to "không", '1' to "một", '2' to "hai", '3' to "ba", '4' to "bốn",
        '5' to "năm", '6' to "sáu", '7' to "bảy", '8' to "tám", '9' to "chín"
    )

    fun n2wSingle(number: String): String {
        val normalized = normalizeDigits(number)
        return normalized.mapNotNull { units[it] }.joinToString(" ")
    }

    fun n2w(number: String): String {
        val negative = number.trim().startsWith('-')
        val raw = normalizeDigits(number)
        if (raw.isEmpty()) return ""

        val chunks = raw.reversed().chunked(3).map { it.reversed() }.reversed()
        val scales = listOf("", "nghìn", "triệu", "tỷ")
        val out = mutableListOf<String>()
        chunks.forEachIndexed { idx, chunk ->
            val words = readHundreds(chunk)
            if (words.isNotBlank()) {
                out += words
                val scale = scales.getOrElse(chunks.size - idx - 1) { "" }
                if (scale.isNotBlank()) out += scale
            }
        }
        val joined = out.joinToString(" ").replace(Regex("\\s+"), " ").trim().ifBlank { "không" }
        return if (negative) "âm $joined" else joined
    }

    private fun normalizeDigits(number: String): String {
        return number.filter { it.isDigit() }.trimStart('0').ifBlank { "0" }
    }

    private fun readHundreds(chunk: String): String {
        val padded = chunk.padStart(3, '0')
        val h = padded[0]
        val t = padded[1]
        val u = padded[2]
        val out = mutableListOf<String>()

        if (h != '0') {
            out += units[h] ?: ""
            out += "trăm"
        }

        if (t == '0' && u != '0' && h != '0') {
            out += "lẻ"
        } else if (t == '1') {
            out += "mười"
        } else if (t > '1') {
            out += units[t] ?: ""
            out += "mươi"
        }

        if (u != '0') {
            val final = when {
                u == '1' && t > '1' -> "mốt"
                u == '5' && t != '0' -> "lăm"
                else -> units[u] ?: ""
            }
            out += final
        }
        return out.joinToString(" ").replace(Regex("\\s+"), " ").trim()
    }
}
