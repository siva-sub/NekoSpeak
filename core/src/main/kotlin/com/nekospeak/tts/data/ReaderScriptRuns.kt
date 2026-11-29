package com.nekospeak.tts.data

/** UTF-16 offsets into the original utterance, for Android highlighting. */
data class ReaderRun(val start: Int, val end: Int)

object ReaderScriptRuns {
    fun split(text: String): List<ReaderRun> {
        val runs = mutableListOf<ReaderRun>()
        var script: Character.UnicodeScript? = null
        var start = 0
        var previousEnd = 0
        var i = 0
        fun east(s: Character.UnicodeScript?) =
            s?.name in setOf("HIRAGANA", "KATAKANA", "HAN", "HANGUL")
        while (i < text.length) {
            val pos = i
            val c = text.codePointAt(i)
            i += Character.charCount(c)
            if (!Character.isLetter(c)) {
                if (
                    Character.getType(c) in
                        setOf(
                            Character.NON_SPACING_MARK.toInt(),
                            Character.COMBINING_SPACING_MARK.toInt(),
                            Character.ENCLOSING_MARK.toInt(),
                        )
                )
                    previousEnd = i
                continue
            }
            val next = Character.UnicodeScript.of(c)
            if (next == Character.UnicodeScript.COMMON || next == Character.UnicodeScript.INHERITED)
                continue
            if (script != null && next != script && !(east(next) && east(script))) {
                var boundary = pos
                for (j in previousEnd until pos) {
                    if (text[j] in "([{（【«“") {
                        boundary = j
                        break
                    }
                }
                runs += ReaderRun(start, boundary)
                start = boundary
            }
            script = next
            previousEnd = i
        }
        runs += ReaderRun(start, text.length)
        return runs
    }
}
