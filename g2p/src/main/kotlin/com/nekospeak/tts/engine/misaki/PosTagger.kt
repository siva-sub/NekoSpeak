package com.nekospeak.tts.engine.misaki

import com.google.gson.Gson
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * On-device port of the ONLY part of spaCy `en_core_web_sm` that upstream `misaki/en.py`
 * consumes: the Penn-Treebank POS tagger. Upstream does
 *
 *     components = ['tok2vec', 'tagger']
 *     self.nlp = spacy.load('en_core_web_sm', enable=components)
 *
 * and reads only `token.tag_`. The component that produces `tag_` is *not* a transformer —
 * it is a hash-embedding CNN, so it is reproduced exactly here:
 *
 *   6 hash-embedding tables (attrs NORM,PREFIX,SUFFIX,SHAPE,SPACY,IS_SPACE)
 *     -> concat(576) -> Maxout(nO=96,nP=3) + LayerNorm
 *     -> 4x residual[expand_window(1) -> Maxout(nO=96,nP=3) + LayerNorm]
 *     -> softmax(96 -> 50 labels) -> argmax
 *
 * All weights are generated from the executed upstream model by
 * `scripts/g2p/export_en_pos_model.py` and shipped as
 * `assets/misaki/pos/en_pos_tagger.bin` + `en_pos_meta.json`.
 *
 * This is what fixes the heteronym errors the regex `G2P.guessTag` produced, e.g.
 * `read` VBD "ɹˈɛd" vs VB "ɹˈid", `record` VB "ɹəkˈɔɹd" vs NN "ɹˈɛkɚd".
 *
 * If the model file is missing the constructor factory returns null and G2P keeps using
 * `guessTag` (same graceful-degradation contract as [BartFallback]).
 */
class PosTagger private constructor(
    private val width: Int,
    private val rows: IntArray,
    private val seeds: IntArray,
    private val labels: List<String>,
    private val symbols: Map<String, Long>,
    private val normExceptions: Map<String, String>,
    private val tables: Array<FloatArray>,
    private val embedMaxoutW: FloatArray,
    private val embedMaxoutB: FloatArray,
    private val embedLnG: FloatArray,
    private val embedLnB: FloatArray,
    private val cnnW: Array<FloatArray>,
    private val cnnB: Array<FloatArray>,
    private val cnnG: Array<FloatArray>,
    private val cnnBeta: Array<FloatArray>,
    private val tagW: FloatArray,
    private val tagB: FloatArray,
) {
    /** One token as the tagger sees it: `token.text` plus whether whitespace follows it. */
    data class TagToken(
        val text: String,
        val hasSpace: Boolean,
        val isSpace: Boolean = false,
        /**
         * `token.norm_`, when the tokenizer's exception table overrides it (e.g. the `na` of
         * `gonna` normalizes to `to`). Null falls back to [PosTagger]'s `normExceptions` /
         * lowercase, which is what a token outside an exception gets.
         */
        val norm: String? = null,
    )

    private val concatWidth = width * ATTR_COUNT

    /**
     * Penn-Treebank tags for the whole token sequence. The tagger is context-sensitive
     * (the CNN sees neighbours), so tokens must be tagged as a sequence, not one at a time.
     */
    fun tag(tokens: List<TagToken>): List<String> {
        if (tokens.isEmpty()) return emptyList()
        val n = tokens.size

        val ids = Array(ATTR_COUNT) { LongArray(n) }
        for (i in 0 until n) {
            val t = tokens[i].text
            ids[0][i] = stringStoreId(tokens[i].norm ?: normExceptions[t] ?: t.lowercase())
            ids[1][i] = stringStoreId(if (t.isEmpty()) "" else t.substring(0, 1))
            ids[2][i] = stringStoreId(if (t.length <= 3) t else t.substring(t.length - 3))
            ids[3][i] = stringStoreId(wordShape(t))
            ids[4][i] = if (tokens[i].hasSpace) 1L else 0L
            ids[5][i] = if (tokens[i].isSpace) 1L else 0L
        }

        // 1. hash-embed: sum the 4 buckets of each of the 6 tables, concatenated per token.
        val embedded = Array(n) { FloatArray(concatWidth) }
        for (a in 0 until ATTR_COUNT) {
            val table = tables[a]
            val nV = rows[a]
            val base = a * width
            for (i in 0 until n) {
                val keys = SpacyHash.thincHashUint64(ids[a][i], seeds[a])
                val dest = embedded[i]
                for (k in 0 until 4) {
                    val row = (SpacyHash.unsignedInt(keys[k]) % nV).toInt()
                    val from = row * width
                    for (j in 0 until width) dest[base + j] += table[from + j]
                }
            }
        }

        // 2. Maxout + LayerNorm down to width, under `with_array(pad=receptive_field)`.
        // MaxoutWindowEncoder wraps the whole stack in `with_array(..., pad=4)`
        // (receptive_field = window_size * depth = cnnW.size for window_size 1).
        // thinc zero-pads the FLATTENED sequence by that many rows on each side and runs
        // every layer over the padded array before slicing the padding off again, so each
        // pad row is itself transformed by every layer and feeds the boundary tokens'
        // deeper layers. Zero-filling the missing neighbour per layer instead — which this
        // port used to do — changes every boundary token's final vector: e.g. spaCy tags
        // `iPhone` NN but the un-padded version gives NNP. Hence the explicit padding here.
        val pad = cnnW.size
        var x = Array(n + 2 * pad) { FloatArray(width) }
        for (i in 0 until n) {
            maxout(embedded[i], embedMaxoutW, embedMaxoutB, width, 3, concatWidth, x[i + pad])
            layerNorm(x[i + pad], embedLnG, embedLnB)
        }

        // 3. Four residual [expand_window -> Maxout -> LayerNorm] blocks.
        for (layer in cnnW.indices) {
            val rows = x.size
            val expanded = FloatArray(3 * width)
            val out = Array(rows) { FloatArray(width) }
            // Each remaining width-one convolution can only reach one neighbour per side.
            // After this block, outer rows beyond that radius cannot affect any returned tag.
            // Keep the original pad and arithmetic for contributing rows (including boundary pads).
            val unused = layer + 1
            for (i in unused until rows - unused) {
                expanded.fill(0f, 0, width)
                expanded.fill(0f, 2 * width, 3 * width)
                if (i > 0) System.arraycopy(x[i - 1], 0, expanded, 0, width)
                System.arraycopy(x[i], 0, expanded, width, width)
                if (i + 1 < rows) System.arraycopy(x[i + 1], 0, expanded, 2 * width, width)
                maxout(expanded, cnnW[layer], cnnB[layer], width, 3, 3 * width, out[i])
                layerNorm(out[i], cnnG[layer], cnnBeta[layer])
                for (j in 0 until width) out[i][j] += x[i][j]
            }
            x = out
        }

        // 4. Linear -> argmax (softmax is monotonic, so argmax over logits is exact).
        return List(n) { i ->
            val vec = x[i + pad]
            var best = 0
            var bestScore = Float.NEGATIVE_INFINITY
            for (o in labels.indices) {
                var score = tagB[o]
                val base = o * width
                for (j in 0 until width) score += tagW[base + j] * vec[j]
                if (score > bestScore) {
                    bestScore = score
                    best = o
                }
            }
            labels[best]
        }
    }

    private fun stringStoreId(s: String): Long {
        if (s.isEmpty()) return 0L
        symbols[s]?.let { return it }
        return SpacyHash.murmur64aUtf8(s)
    }

    /** `spacy.lang.lex_attrs.word_shape`. */
    private fun wordShape(text: String): String {
        if (text.length >= 100) return "LONG"
        val sb = StringBuilder(text.length)
        var last = '\u0000'
        var seq = 0
        for (c in text) {
            val sc =
                when {
                    c.isLetter() && c.isUpperCase() -> 'X'
                    c.isLetter() -> 'x'
                    c.isDigit() -> 'd'
                    else -> c
                }
            if (sc == last) {
                seq++
            } else {
                seq = 0
                last = sc
            }
            if (seq < 4) sb.append(sc)
        }
        return sb.toString()
    }

    /** thinc `Maxout`: `Y = X @ W^T + b`, reshape (nO, nP), max over pieces. */
    private fun maxout(
        x: FloatArray,
        w: FloatArray,
        b: FloatArray,
        nO: Int,
        nP: Int,
        nI: Int,
        out: FloatArray,
    ) {
        for (o in 0 until nO) {
            var best = Float.NEGATIVE_INFINITY
            for (p in 0 until nP) {
                val idx = o * nP + p
                var sum = b[idx]
                val base = idx * nI
                for (i in 0 until nI) sum += w[base + i] * x[i]
                if (sum > best) best = sum
            }
            out[o] = best
        }
    }

    /** thinc `LayerNorm` (bias-free moments; `var + 1e-8`), then `G * x_hat + b`. */
    private fun layerNorm(
        x: FloatArray,
        g: FloatArray,
        b: FloatArray,
    ) {
        val n = x.size
        var mean = 0f
        for (v in x) mean += v
        mean /= n
        var variance = 0f
        for (v in x) {
            val d = v - mean
            variance += d * d
        }
        variance /= n
        val inv = (1.0 / kotlin.math.sqrt(variance + 1e-8)).toFloat()
        for (i in 0 until n) x[i] = (x[i] - mean) * inv * g[i] + b[i]
    }

    private data class PosMeta(
        val version: Int = 0,
        val attrs: List<String> = emptyList(),
        val rows: List<Int> = emptyList(),
        val width: Int = 0,
        val seeds: List<Int> = emptyList(),
        val labels: List<String> = emptyList(),
        val symbols: Map<String, Long> = emptyMap(),
        val normExceptions: Map<String, String> = emptyMap(),
        val tensors: List<TensorMeta> = emptyList(),
    )

    private data class TensorMeta(
        val name: String = "",
        val offset: Long = 0,
        val shape: List<Int> = emptyList(),
    )

    companion object {
        private const val TAG = "PosTagger"
        private const val ATTR_COUNT = 6
        const val ASSET_DIR = "misaki/pos"
        const val MODELS_DIR = "misaki_pos"
        private const val BIN_NAME = "en_pos_tagger.bin"
        private const val META_NAME = "en_pos_meta.json"

        /**
         * Load the bundled model, preferring a downloaded copy under `filesDir/misaki_pos`
         * (so it can be updated without shipping a new APK) and falling back to the asset.
         * Returns null when neither is present, so G2P keeps the `guessTag` heuristic.
         */
        fun create(resources: G2pResources): PosTagger? {
            val dir = File(resources.filesDir, MODELS_DIR)
            val bin = File(dir, BIN_NAME)
            val meta = File(dir, META_NAME)
            if (bin.exists() && meta.exists()) {
                loadFromFiles(bin, meta, resources)?.let { return it }
            }
            return try {
                val binBytes = resources.open("$ASSET_DIR/$BIN_NAME").use { it.readBytes() }
                val metaJson = resources.open("$ASSET_DIR/$META_NAME").use { it.bufferedReader().readText() }
                load(binBytes, metaJson)
            } catch (t: Throwable) {
                resources.log("warn", TAG, "POS model unavailable; English will use the guessTag heuristic", t)
                null
            }
        }

        /** Test/offline entry point: load from explicit files without an Android Context. */
        internal fun loadFromFiles(
            bin: File,
            meta: File,
            resources: G2pResources? = null,
        ): PosTagger? =
            try {
                load(bin.readBytes(), meta.readText())
            } catch (t: Throwable) {
                resources?.log("warn", TAG, "POS model load failed from $bin", t)
                null
            }

        internal fun load(
            binBytes: ByteArray,
            metaJson: String,
        ): PosTagger {
            val meta = Gson().fromJson(metaJson, PosMeta::class.java)
            require(meta.attrs.size == ATTR_COUNT) { "expected $ATTR_COUNT attrs, got ${meta.attrs}" }
            require(meta.rows.size == ATTR_COUNT) { "expected $ATTR_COUNT rows, got ${meta.rows}" }
            require(meta.seeds.size == ATTR_COUNT) { "expected $ATTR_COUNT seeds, got ${meta.seeds}" }

            val buffer = ByteBuffer.wrap(binBytes).order(ByteOrder.LITTLE_ENDIAN)
            val tensors = HashMap<String, FloatArray>(meta.tensors.size)
            for (t in meta.tensors) {
                val count = t.shape.fold(1) { acc, d -> acc * d }
                val floats = FloatArray(count)
                buffer.position(t.offset.toInt())
                buffer.asFloatBuffer().get(floats)
                tensors[t.name] = floats
            }

            fun tensor(name: String): FloatArray = tensors[name] ?: error("missing tensor $name")

            return PosTagger(
                width = meta.width,
                rows = meta.rows.toIntArray(),
                seeds = meta.seeds.toIntArray(),
                labels = meta.labels,
                symbols = meta.symbols,
                normExceptions = meta.normExceptions,
                tables = Array(ATTR_COUNT) { tensor("embed$it") },
                embedMaxoutW = tensor("embedMaxoutW"),
                embedMaxoutB = tensor("embedMaxoutB"),
                embedLnG = tensor("embedLnG"),
                embedLnB = tensor("embedLnB"),
                cnnW = Array(4) { tensor("cnn${it}W") },
                cnnB = Array(4) { tensor("cnn${it}B") },
                cnnG = Array(4) { tensor("cnn${it}G") },
                cnnBeta = Array(4) { tensor("cnn${it}b") },
                tagW = tensor("tagW"),
                tagB = tensor("tagB"),
            )
        }
    }
}
