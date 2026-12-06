package com.nekospeak.tts.engine.misaki

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

/**
 * Jieba-style Chinese word segmenter using DAG + dynamic programming.
 * Port of jieba algorithm to pure Kotlin.
 *
 * Algorithm:
 * 1. Build DAG (Directed Acyclic Graph) from text - all possible word paths
 * 2. Calculate optimal route using dynamic programming (maximize word weights)
 * 3. Segment text along optimal path
 */
class JiebaSegmenter {
    companion object {
        private const val TAG = "JiebaSegmenter"
    }

    private var dict: MutableMap<String, Float> = mutableMapOf()
    private var loaded = false

    /** Sum of every dictionary frequency — jieba's `Tokenizer.total`. */
    private var totalFrequency = 0.0

    // -------------------------------------------------------------------------------------
    // jieba `finalseg` — the HMM second stage.
    //
    // `jieba.__cut_DAG` accumulates runs of single-character words into a buffer and then
    // hands each run to `finalseg.cut`, which runs a B/M/E/S Viterbi over that run. Without
    // this stage a run like 一九八零 can be cut differently from Python jieba, which loses a
    // syllable and moves a word-boundary space (see ZhG2PParityTest). Dictionary DAG+DP alone
    // is NOT jieba's segmentation.
    //
    // `start_P` and `trans_P` are copied verbatim from jieba (they are 4 and 8 numbers); the
    // 35,224-entry `emit_P` table ships as `assets/misaki/zh/finalseg_emit.txt`.
    // -------------------------------------------------------------------------------------

    /** jieba `MIN_FLOAT`. */
    private val minFloat = -3.14e100

    /** jieba `start_P`, verbatim. */
    private val startP =
        mapOf(
            'B' to -0.26268660809250016,
            'E' to -3.14e100,
            'M' to -3.14e100,
            'S' to -1.4652633398537678,
        )

    /** jieba `trans_P`, verbatim. */
    private val transP: Map<Char, Map<Char, Double>> =
        mapOf(
            'B' to mapOf('E' to -0.51082562376599, 'M' to -0.916290731874155),
            'E' to mapOf('B' to -0.5897149736854513, 'S' to -0.8085250474669937),
            'M' to mapOf('E' to -0.33344856811948514, 'M' to -1.2603623820268226),
            'S' to mapOf('B' to -0.7211965654669841, 'S' to -0.6658631448798212),
        )

    /** jieba `PrevStatus`, verbatim. */
    private val prevStatus = mapOf('B' to "ES", 'M' to "MB", 'S' to "SE", 'E' to "BM")

    /** Emit log-probabilities, indexed by B/E/M/S. */
    private val emitB = HashMap<Char, Double>(8_192)
    private val emitE = HashMap<Char, Double>(8_192)
    private val emitM = HashMap<Char, Double>(8_192)
    private val emitS = HashMap<Char, Double>(16_384)

    /** `re_han = re.compile("([\u4E00-\u9FD5]+)")` — note the range ends at U+9FD5. */
    private val reHan = Regex("([\u4E00-\u9FD5]+)")

    /** `re_skip = re.compile("([a-zA-Z0-9]+(?:\.\\d+)?%?)")` */
    private val reSkip = Regex("([a-zA-Z0-9]+(?:\\.\\d+)?%?)")

    private fun emitFor(state: Char): HashMap<Char, Double> =
        when (state) {
            'B' -> emitB
            'E' -> emitE
            'M' -> emitM
            else -> emitS
        }

    /**
     * Parse `assets/misaki/zh/finalseg_emit.txt` (`state<TAB>char<TAB>logprob`).
     *
     * Generate with `scripts/g2p/gen_zh_finalseg.py`.
     */
    internal fun loadFinalseg(lines: Sequence<String>) {
        for (line in lines) {
            val p = line.split('\t')
            if (p.size < 3 || p[0].isEmpty() || p[1].isEmpty()) continue
            val v = p[2].toDoubleOrNull() ?: continue
            emitFor(p[0][0])[p[1][0]] = v
        }
    }

    /** Total emit entries loaded (upstream: 35,224). Used by tests. */
    internal fun emitEntryCount(): Int = emitB.size + emitE.size + emitM.size + emitS.size

    /**
     * jieba `finalseg.viterbi`. Returns the B/M/E/S state path for [obs].
     */
    private fun viterbi(obs: String): CharArray {
        val n = obs.length
        val states = "BMES"
        val v = Array(n) { HashMap<Char, Double>(4) }
        var path = HashMap<Char, MutableList<Char>>(4)

        for (y in states) {
            v[0][y] = (startP[y] ?: minFloat) + (emitFor(y)[obs[0]] ?: minFloat)
            path[y] = mutableListOf(y)
        }
        for (t in 1 until n) {
            val newPath = HashMap<Char, MutableList<Char>>(4)
            for (y in states) {
                val emP = emitFor(y)[obs[t]] ?: minFloat
                var bestProb = Double.NEGATIVE_INFINITY
                var bestState = 'S'
                for (y0 in prevStatus[y] ?: "") {
                    val prob =
                        (v[t - 1][y0] ?: minFloat) +
                            (transP[y0]?.get(y) ?: minFloat) + emP
                    if (prob > bestProb) {
                        bestProb = prob
                        bestState = y0
                    }
                }
                v[t][y] = bestProb
                val prefix = path[bestState] ?: mutableListOf(bestState)
                newPath[y] = ArrayList(prefix).also { it.add(y) }
            }
            path = newPath
        }

        var bestProb = Double.NEGATIVE_INFINITY
        var bestState = 'S'
        for (y in "ES") {
            val prob = v[n - 1][y] ?: minFloat
            if (prob > bestProb) {
                bestProb = prob
                bestState = y
            }
        }
        return (path[bestState] ?: mutableListOf('S')).toCharArray()
    }

    /** jieba `finalseg.__cut` for one Han block. */
    private fun cutBlock(block: String): List<String> {
        val out = ArrayList<String>()
        val posList = viterbi(block)
        var begin = 0
        var nexti = 0
        for (i in block.indices) {
            when (posList[i]) {
                'B' -> {
                    begin = i
                }

                'E' -> {
                    out.add(block.substring(begin, i + 1))
                    nexti = i + 1
                }

                'S' -> {
                    out.add(block[i].toString())
                    nexti = i + 1
                }
            }
        }
        if (nexti < block.length) out.add(block.substring(nexti))
        return out
    }

    /**
     * jieba `finalseg.cut`. `Force_Split_Words` is always empty for this app (only
     * `load_userdict` with frequency 0 populates it, and misaki never does that).
     */
    private fun finalsegCut(sentence: String): List<String> {
        val out = ArrayList<String>()
        for (blk in splitWithCaptures(reHan, sentence)) {
            if (blk.isEmpty()) continue
            if (reHan.matches(blk)) {
                out.addAll(cutBlock(blk))
            } else {
                for (x in splitWithCaptures(reSkip, blk)) if (x.isNotEmpty()) out.add(x)
            }
        }
        return out
    }

    /**
     * Python `re.split` semantics for a pattern WITH a capturing group: the captured text is
     * interleaved between the non-matching pieces.
     *
     * Kotlin's `Regex.split` DROPS capture groups (Java `Pattern.split` behaviour). Using it
     * directly made every Han block disappear, so `finalsegCut` returned nothing and the
     * leading words of a sentence were silently lost — e.g. 我去银行取钱 became 银行取钱.
     */
    private fun splitWithCaptures(
        regex: Regex,
        input: String,
    ): List<String> {
        val out = ArrayList<String>()
        var last = 0
        for (m in regex.findAll(input)) {
            if (m.range.first < last) continue
            out.add(input.substring(last, m.range.first))
            for (g in 1 until m.groupValues.size) out.add(m.groupValues[g])
            last = m.range.last + 1
        }
        out.add(input.substring(last))
        return out
    }

    /**
     * Minimal built-in dictionary for basic segmentation.
     * Used when Context is not available or for fallback.
     */
    private val builtInDict: Map<String, Float> =
        mapOf(
            "我" to 100000f,
            "喜欢" to 9568f,
            "中文" to 7234f,
            "中华人民共和国" to 6892f,
            "北京" to 5891f,
            "天安门" to 5234f,
            "上海" to 4789f,
            "中国" to 8976f,
        )

    /**
     * Load dictionary from assets (if Context available) or use built-in.
     * Can be called without Context to use built-in dictionary.
     */
    suspend fun load(context: G2pResources? = null) = withContext(Dispatchers.IO) { loadTables(context) }

    internal fun loadTables(context: G2pResources?) {
        if (loaded) return

        if (context != null) {
            // Upstream misaki segments Chinese with real jieba: 349,046 dictionary words
            // plus the finalseg HMM tables. Both ship as assets generated by
            // scripts/g2p/gen_zh_assets.py and gen_zh_finalseg.py. The old asset path
            // (empty `jieba/`) silently fell back to an 8-word built-in dictionary.
            if (loadAssetDict(context, "misaki/zh/jieba_dict.txt", "jieba/dict.txt")) {
                loadAssetLines(context, "misaki/zh/finalseg_emit.txt") { loadFinalseg(it) }
                context.log("info",
                    TAG,
                    "jieba ready: ${dict.size} words, ${emitEntryCount()} finalseg emit entries",
                )
                return
            }
        }

        // Fall back to built-in dictionary
        dict.putAll(builtInDict)
        totalFrequency = dict.values.sumOf { it.toDouble() }
        loaded = true
        context?.log("warn", TAG, "Using built-in jieba dictionary: ${dict.size} words (segmentation degraded)")
    }

    /**
     * Prefer an existing installed copy; otherwise stream the bundled dictionary.
     * Returns false when the asset is absent.
     */
    private fun loadAssetDict(
        context: G2pResources,
        assetPath: String,
        legacyPath: String,
    ): Boolean {
        try {
            val target = File(context.filesDir, assetPath.substringAfterLast('/'))
            if (target.isFile && target.length() >= 1024) {
                loadFromFile(target) // Respect existing installed copies/overrides.
            } else {
                // First use needs a reader, not a second copy of the asset. Concurrent
                // frontends must never see a partially written dictionary in filesDir.
                context.open(assetPath).bufferedReader().use { loadDictionary(it) }
            }
            return true
        } catch (e: Exception) {
            context.log("warn", TAG, "Asset '$assetPath' unavailable, trying legacy '$legacyPath'", e)
        }
        return try {
            val legacy = File(context.filesDir, legacyPath)
            if (!legacy.exists()) {
                false
            } else {
                loadFromFile(legacy)
                true
            }
        } catch (e2: Exception) {
            context.log("warn", TAG, "Legacy jieba dictionary also unavailable", e2)
            false
        }
    }

    /** Stream an asset's lines into [sink] without materialising the whole file twice. */
    private fun loadAssetLines(
        context: G2pResources,
        assetPath: String,
        sink: (Sequence<String>) -> Unit,
    ) {
        try {
            context
                .open(assetPath)
                .bufferedReader()
                .use { sink(it.lineSequence()) }
        } catch (e: Exception) {
            context.log("error", TAG, "Asset '$assetPath' missing - related stage disabled", e)
        }
    }

    /**
     * Initialize with built-in dictionary (no Context needed).
     * Useful for testing.
     */
    fun loadBuiltin() {
        if (loaded) return
        dict.putAll(builtInDict)
        loaded = true
    }

    /** Test/dev seam: load a jieba-format dictionary from an explicit file. */
    internal fun loadFromFile(file: File) = file.bufferedReader().use { loadDictionary(it) }

    private fun loadDictionary(reader: BufferedReader) {
        val weights = mutableMapOf<String, Float>()
        val fields = Regex("\\s+")
        reader.forEachLine { line ->
            val parts = line.split(fields)
            if (parts.isNotEmpty()) {
                val word = parts[0]
                val weight = if (parts.size >= 2) parts[1].toFloatOrNull() ?: 1.0f else 1.0f
                weights[word] = weight
            }
        }
        dict = weights
        totalFrequency = weights.values.sumOf { it.toDouble() }
        // Without this, segment() takes its `!loaded` character-by-character fallback and
        // never runs the DAG/DP at all.
        loaded = true
    }

    /**
     * Segment Chinese text into words using jieba DAG + DP algorithm.
     *
     * @param text Chinese text to segment
     * @return List of word segments
     */
    fun segment(text: String): List<String> {
        if (text.isBlank() || !loaded) {
            // Fallback to character-by-character
            if (text.isEmpty()) return emptyList()
            return if (text.all { it.code in 0x4E00..0x9FFF }) {
                text.map { it.toString() }
            } else {
                listOf(text)
            }
        }

        // Upstream `jieba.__cut_DAG`: accumulate runs of single-character words, then hand
        // each run to finalseg (which is the HMM above), because raw DAG+DP over-segments
        // unknown sequences.
        val dag = buildDAG(text)
        val route = calcRoute(text, dag)

        val result = mutableListOf<String>()
        val buf = StringBuilder()

        fun flushBuf() {
            if (buf.isEmpty()) return
            val b = buf.toString()
            when {
                b.length == 1 -> result.add(b)

                // If the whole buffer is itself a dictionary word, jieba emits its
                // characters individually instead of running finalseg.
                dict.containsKey(b) -> b.forEach { result.add(it.toString()) }

                else -> result.addAll(finalsegCut(b))
            }
            buf.setLength(0)
        }

        var x = 0
        while (x < text.length) {
            val y = route[x] ?: (x + 1)
            val word = text.substring(x, y)
            if (y - x == 1) {
                buf.append(word)
            } else {
                flushBuf()
                result.add(word)
            }
            x = y
        }
        flushBuf()

        return result
    }

    /**
     * Build Directed Acyclic Graph (DAG) for all possible word segments.
     * For each position i, find all end positions j where text[i:j] is a known word.
     * Always includes single character edge as fallback.
     *
     * @param text Chinese text
     * @return Map of start position -> list of end positions
     */
    fun buildDAG(text: String): Map<Int, List<Int>> {
        val dag = mutableMapOf<Int, MutableList<Int>>()
        val n = text.length

        for (i in 0 until n) {
            val ends = mutableListOf<Int>()
            var foundDictWord = false
            var j = i

            // Try to find words starting at position i
            while (j < n) {
                val word = text.substring(i, j + 1)
                if (dict.containsKey(word)) {
                    ends.add(j + 1)
                    if (j > i) foundDictWord = true // Multi-char word found
                }
                j++
            }

            // Always include single character edge
            ends.add(i + 1)

            dag[i] = ends
        }

        return dag
    }

    /**
     * Calculate optimal route through DAG using dynamic programming.
     * Maximize total weight, preferring longer words with high frequency.
     *
     * @param text Chinese text
     * @param dag DAG from buildDAG()
     * @return Map of start position -> optimal end position
     */
    private fun calcRoute(
        text: String,
        dag: Map<Int, List<Int>>,
    ): Map<Int, Int> {
        val n = text.length
        val route = mutableMapOf<Int, Int>()

        // Dynamic programming: route[i] = max weight path starting at i
        // We'll use forward DP from right to left

        // Upstream jieba (`Tokenizer.calc`) scores every candidate - including the
        // single-character fallback edge - as:
        //
        //     log(FREQ.get(word) or 1) - log(total) + route[end][0]
        //
        // Using the RAW frequency instead (as this port previously did) maximises the sum of
        // raw counts, which systematically prefers many short segments over one
        // high-frequency long word. That split 银行 into 银|行, so the phrase dictionary was
        // never consulted and 行 was read xing2 instead of hang2.
        val logTotal = if (totalFrequency > 0.0) kotlin.math.ln(totalFrequency) else 0.0
        val weight = DoubleArray(n + 1)

        for (i in n - 1 downTo 0) {
            var maxW = Double.NEGATIVE_INFINITY
            var bestEnd = i + 1

            for (end in dag[i] ?: listOf(i + 1)) {
                val word = text.substring(i, end)
                val freq = dict[word]?.toDouble()?.takeIf { it > 0.0 } ?: 1.0
                val totalWeight = kotlin.math.ln(freq) - logTotal + weight[end]

                // Python uses max((prob, end), ...) which prefers the LARGER end on ties.
                if (totalWeight >= maxW) {
                    maxW = totalWeight
                    bestEnd = end
                }
            }

            weight[i] = if (maxW == Double.NEGATIVE_INFINITY) 0.0 else maxW
            route[i] = bestEnd
        }

        return route
    }
}
