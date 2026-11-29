package com.nekospeak.tts.data

/** Conservative shared-script refinement. All cuts remain offsets into the untouched original. */
object ReaderClauseRuns {
    private val words = Regex("[\\p{L}\\p{M}]+")
    private val separators = Regex("[.!?;:،؛؟。！？,\n]+[\\p{Z}\\s]*")

    fun refine(
        text: String,
        run: ReaderRun,
        detect: (String) -> Pair<String?, Float>,
    ): List<ReaderRun> {
        val source = text.substring(run.start, run.end)
        if (source.length < 12 || SelectionScript.candidates(source).size < 2) return listOf(run)
        fun evidence(s: String) = detect(s).takeIf { it.second >= .65f }?.first
        val sections = mutableListOf<Int>()
        var previous = 0
        var last: String? = null
        val cuts =
            (separators
                .findAll(source)
                .take(24)
                .map { it.range.last + 1 }
                .filter { it < source.length }
                .toList() + source.length)
        for (end in cuts) {
            val piece = source.substring(previous, end)
            if (piece.count(Char::isLetter) < 2) continue
            val code = if (cuts.size > 1) evidence(piece) else null
            if (previous > 0 && code != null && last != null && code != last) sections += previous
            val w = words.findAll(piece).take(32).toList()
            var tail = code
            if (w.size >= 6) {
                fun window(start: Int, endExclusive: Int) =
                    piece.substring(w[start].range.first, w[endExclusive - 1].range.last + 1)
                val width = minOf(5, w.size / 2)
                val a = evidence(window(0, width))
                val b = evidence(window(w.size - width, w.size))
                // Short windows in related languages frequently disagree inside monolingual text.
                val close =
                    listOf(
                        setOf("ms", "id"),
                        setOf("da", "no", "nb", "nn", "sv"),
                        setOf("hr", "bs", "sr"),
                        setOf("cs", "sk"),
                    )
                if (a != null && b != null && a != b && close.none { a in it && b in it }) {
                    var best = -1
                    var highest = 0f
                    for (i in 3..w.size - 3) {
                        val left = detect(window(maxOf(0, i - 5), i))
                        val right = detect(window(i, minOf(w.size, i + 5)))
                        val score = left.second + right.second
                        if (
                            left.first == a &&
                                right.first == b &&
                                minOf(left.second, right.second) >= .65f &&
                                score > highest
                        ) {
                            best = i
                            highest = score
                        }
                    }
                    if (best >= 0) {
                        sections += previous + w[best].range.first
                        tail = b
                    }
                }
            }
            if (tail != null) last = tail
            previous = end
        }
        if (sections.isEmpty()) return listOf(run)
        val edges = listOf(0) + sections.distinct().sorted() + source.length
        return edges.zipWithNext { a, b -> ReaderRun(run.start + a, run.start + b) }
    }
}
