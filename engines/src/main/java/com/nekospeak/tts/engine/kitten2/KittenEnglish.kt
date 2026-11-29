package com.nekospeak.tts.engine.kitten2

import java.text.Normalizer

/** Kitten Tiny English: normalize BEFORE G2P; fold and chunk in the training vocabulary. */
internal object KittenEnglish {
    private val link = Regex("https?://\\S+|www\\.\\S+", RegexOption.IGNORE_CASE)
    private val email = Regex("\\b[\\w.+-]+@[\\w-]+\\.[\\w.]+\\b")
    private val clock = Regex("\\b(1[0-2]|[1-9]):([0-5][0-9])\\s*([ap])\\.?m\\.?\\b", RegexOption.IGNORE_CASE)
    fun normalize(text: String): String {
        val s = Normalizer.normalize(text, Normalizer.Form.NFKC).replace('’', '\'').replace('‘', '\'')
        val times = clock.replace(email.replace(link.replace(s, " link "), " email address ")) { m ->
            val minutes = m.groupValues[2]
            val spoken = when { minutes == "00" -> ""; minutes.startsWith("0") -> "oh ${minutes.last()}"; else -> minutes }
            "${m.groupValues[1]} $spoken ${m.groupValues[3].uppercase()} M"
        }
        return times.replace("×", " times ").replace("÷", " divided by ").replace("=", " equals ")
            .replace("<", " less than ").replace(">", " greater than ")
    }

    fun fold(phones: String, mini: Boolean): String = buildString(phones.length) {
        for (c in phones) when (c) {
            'ɭ', 'ɫ' -> append('l'); 'ɵ' -> append('ø'); 'ε' -> append('ɛ'); ' ' -> append(' ')
            '̪', '̩', '̍', '̯', '{', '}', '[', ']', '¿', '¡' -> Unit
            'g' -> append(if (mini) 'ɡ' else c)
            ' ', '\t' -> append(if (mini) ' ' else c)
            '«', '»', '‘', '’', '\'', '~', '·', '#' -> if (!mini) append(c)
            else -> append(c)
        }
    }

    fun chunks(text: String, g2p: (String) -> String): List<String> {
        val normalized = normalize(text)
        val whole = g2p(normalized).trim()
        if (whole.length <= 350) return listOf(whole)
        val result = mutableListOf<String>(); var current = ""
        for (sentence in normalized.split(Regex("(?<=[.!?…।])\\s+"))) {
            var rest = g2p(sentence).trim()
            while (rest.isNotEmpty()) {
                val split = if (rest.length <= 350) rest.length else rest.lastIndexOf(' ',349).takeIf { it > 0 } ?: 350
                val part = rest.take(split); rest = rest.substring(split).trimStart()
                if (current.isNotEmpty() && current.length + 1 + part.length > 350) { result.add(current); current = "" }
                current = if (current.isEmpty()) part else "$current $part"
            }
        }
        if (current.isNotEmpty()) result.add(current)
        return result
    }
}
