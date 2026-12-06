package com.nekospeak.tts.engine.misaki

/**
 * Vietnamese G2P engine with dialect support.
 * Supports Northern (Hanoi), Central (Huế), and Southern (HCMC) pronunciation variants.
 * Default dialect is "north" (Northern Hanoi).
 * 
 * @param dialect Dialect code: "north", "central", or "south" (default: "north")
 * @param foreignFallback Optional fallback function for foreign words
 */
class ViG2pNative(
    private val dialect: String = "north",
    private val foreignFallback: ((String) -> String?)? = null
) {
    private val wordRegex = Regex("[\u00C0-\u1EF9A-Za-z]+|[0-9]+|[^\\s]")

    // Dialect-specific phoneme tables
    private val onsets = when (dialect) {
        "south" -> ViDialectTables.SOUTHERN_ONSETS
        "central" -> ViDialectTables.CENTRAL_ONSETS
        else -> ViDialectTables.NORTHERN_ONSETS
    }

    private val codas = when (dialect) {
        "south" -> ViDialectTables.SOUTHERN_CODAS
        "central" -> ViDialectTables.CENTRAL_CODAS
        else -> ViDialectTables.NORTHERN_CODAS
    }

    private val tones = when (dialect) {
        "south" -> ViDialectTables.SOUTHERN_TONES
        "central" -> ViDialectTables.CENTRAL_TONES
        else -> ViDialectTables.NORTHERN_TONES
    }

    private val nuclei = when (dialect) {
        "south" -> ViDialectTables.SOUTHERN_NUCLEI
        "central" -> ViDialectTables.CENTRAL_NUCLEI
        else -> ViDialectTables.NORTHERN_NUCLEI
    }

    private val offglides = when (dialect) {
        "south" -> ViDialectTables.SOUTHERN_OFFGLIDES
        "central" -> ViDialectTables.CENTRAL_ONGLIDES
        else -> ViDialectTables.NORTHERN_OFFGLIDES
    }

    private val onglides = when (dialect) {
        "south" -> ViDialectTables.SOUTHERN_ONGLIDES
        "central" -> ViDialectTables.CENTRAL_ONGLIDES
        else -> ViDialectTables.NORTHERN_ONGLIDES
    }

    private val onoffglides = when (dialect) {
        "south" -> ViDialectTables.SOUTHERN_ONOFFGLIDES
        "central" -> ViDialectTables.CENTRAL_ONOFFGLIDES
        else -> ViDialectTables.NORTHERN_ONOFFGLIDES
    }

    // Tone folding map (same for all dialects)
    private val toneFold = mapOf(
        'á' to 'a', 'à' to 'a', 'ả' to 'a', 'ã' to 'a', 'ạ' to 'a',
        'ấ' to 'â', 'ầ' to 'â', 'ẩ' to 'â', 'ẫ' to 'â', 'ậ' to 'â',
        'ắ' to 'ă', 'ằ' to 'ă', 'ẳ' to 'ă', 'ẵ' to 'ă', 'ặ' to 'ă',
        'é' to 'e', 'è' to 'e', 'ẻ' to 'e', 'ẽ' to 'e', 'ẹ' to 'e',
        'ế' to 'ê', 'ề' to 'ê', 'ể' to 'ê', 'ễ' to 'ê', 'ệ' to 'ê',
        'í' to 'i', 'ì' to 'i', 'ỉ' to 'i', 'ĩ' to 'i', 'ị' to 'i',
        'ó' to 'o', 'ò' to 'o', 'ỏ' to 'o', 'õ' to 'o', 'ọ' to 'o',
        'ố' to 'ô', 'ồ' to 'ô', 'ổ' to 'ô', 'ỗ' to 'ô', 'ộ' to 'ô',
        'ớ' to 'ơ', 'ờ' to 'ơ', 'ở' to 'ơ', 'ỡ' to 'ơ', 'ợ' to 'ơ',
        'ú' to 'u', 'ù' to 'u', 'ủ' to 'u', 'ũ' to 'u', 'ụ' to 'u',
        'ứ' to 'ư', 'ừ' to 'ư', 'ử' to 'ư', 'ữ' to 'ư', 'ự' to 'ư',
        'ý' to 'y', 'ỳ' to 'y', 'ỷ' to 'y', 'ỹ' to 'y', 'ỵ' to 'y'
    )

    fun toIpa(text: String): String {
        if (text.isBlank()) return ""
        val out = mutableListOf<String>()
        for (m in wordRegex.findAll(text)) {
            val token = m.value
            if (token.all { it.isWhitespace() }) continue
            if (!token.any { it.isLetter() }) {
                out += token
                continue
            }
            val lowered = token.lowercase()
            val converted = convertWord(lowered)
            if (converted != null) {
                out += converted
            } else {
                val fallback = if (isLikelyForeign(lowered)) {
                    foreignFallback?.invoke(lowered)
                } else {
                    null
                }
                out += fallback ?: token
            }
        }
        return out.joinToString(" ").replace(Regex("\\s+"), " ").trim()
    }

    private fun isLikelyForeign(token: String): Boolean {
        if (token.any { it in toneFold.keys }) return false
        if (token.any { it in "ăâđêôơư" }) return false
        return token.all { it in 'a'..'z' || it == '-' || it == '\'' }
    }

    private fun convertWord(word: String): String? {
        if (word.isBlank()) return null
        val folded = foldTone(word)

        var onset = ""
        var onsetLen = 0
        for (len in listOf(3, 2, 1)) {
            if (folded.length >= len) {
                val o = folded.substring(0, len)
                val mapped = onsets[o]
                if (mapped != null) {
                    onset = mapped
                    onsetLen = len
                    break
                }
            }
        }

        var coda = ""
        var codaLen = 0
        for (len in listOf(2, 1)) {
            if (folded.length > onsetLen + len) {
                val c = folded.substring(folded.length - len)
                val mapped = codas[c]
                if (mapped != null) {
                    coda = mapped
                    codaLen = len
                    break
                }
            }
        }

        val nucleusRaw = folded.substring(onsetLen, folded.length - codaLen)
        val nucleus = onoffglides[nucleusRaw]
            ?: offglides[nucleusRaw]
            ?: onglides[nucleusRaw]
            ?: nuclei[nucleusRaw]
            ?: return null

        var tone = "1"
        for (c in word) {
            val t = tones[c]
            if (t != null) {
                if (t != "1" || tone == "1") {
                    tone = t
                }
            }
        }

        var finalCoda = coda
        if (coda == "k" && nucleus in setOf("u", "o", "ɔ")) finalCoda = "k͡p"
        if (coda == "ŋ" && nucleus in setOf("u", "o", "ɔ")) finalCoda = "ŋ͡m"

        return onset + nucleus + finalCoda + tone
    }

    private fun foldTone(word: String): String {
        val sb = StringBuilder(word.length)
        for (c in word) sb.append(toneFold[c] ?: c)
        return sb.toString()
    }
}
