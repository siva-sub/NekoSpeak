package com.nekospeak.tts.engine.kokoro

/**
 * Faithful port of the Kokoro frontend that sits **between** misaki G2P and the ONNX graph.
 *
 * Ground truth:
 *   kokoro : hexgrad/kokoro @ dfb907a02bba8152ca444717ca5d78747ccb4bec  (`kokoro/pipeline.py`,
 *            `kokoro/model.py`)
 *   misaki : hexgrad/misaki @ fba1236595f2d2bf21d414ba6e57d25256afada3
 *
 * Three rules in here are easy to get subtly wrong and each one audibly changes output:
 *
 * ### 1. The style row is chosen by PHONEME STRING LENGTH, not token count
 * ```python
 * @staticmethod
 * def infer(model, ps, pack, speed=1):
 *     if callable(speed):
 *         speed = speed(len(ps))
 *     return model(ps, pack[len(ps)-1], speed, return_output=True)
 * ```
 * `pack` is a `[n_rows, 256]` voice tensor; the row is `len(ps) - 1` where `ps` is the
 * **phoneme string** actually handed to the model. Picking it from `tokens.size` (the
 * pre-existing behaviour in `KokoroEngine`) selects a different prosody/style row.
 * `voices-v1.0.bin` ships 510 rows per voice, exactly matching the 510-phoneme cap.
 *
 * ### 2. Tokens are per-character with unknowns dropped
 * ```python
 * input_ids = list(filter(lambda i: i is not None, map(self.vocab.get, phonemes)))
 * input_ids = torch.LongTensor([[0, *input_ids, 0]])
 * ```
 * See [KokoroVocab].
 *
 * ### 3. Long phoneme strings are split at punctuation (upstream `waterfall_last`)
 * ```python
 * waterfall = ['!.?…', ':;', ',—']
 * bumps     = [')', '”']
 * ```
 * The split point is the LAST punctuation hit of the highest-priority class, extended by
 * one token when the next token is a closing `)` or `”`, and only accepted when the
 * remaining chunk still fits the 510 limit. Falls back to the whole list.
 */
internal object KokoroPipeline {
    /** `KModel.context_length` 512 minus the two `[0, *, 0]` pad slots. */
    const val MAX_PHONEMES = KokoroVocab.MAX_PHONEMES

    /**
     * Punctuation classes tried in priority order, most preferred split first
     * (upstream `KPipeline.waterfall_last(waterfall=...)`).
     */
    private val WATERFALL = listOf("!.?…", ":;", ",—")

    /** Characters that should stay attached to the preceding split token (upstream `bumps`). */
    private val BUMPS = setOf(')', '”')

    /**
     * Upstream `pack[len(ps) - 1]`.
     *
     * @param phonemeLength length of the phoneme string fed to the model for this call
     * @param numVectors    number of style rows available in the loaded voice tensor
     */
    fun styleRowFor(
        phonemeLength: Int,
        numVectors: Int,
    ): Int {
        if (numVectors <= 0) return 0
        // Upstream indexes len(ps)-1 directly. Empty/short input can only happen here via
        // our own sentence splitting, so clamp rather than throw (same row upstream would
        // pick for a 1-char string).
        return (phonemeLength - 1).coerceIn(0, numVectors - 1)
    }

    /** Phoneme string -> `[0, *ids, 0]`, exactly as `KModel.forward` builds it. */
    fun tokenIds(phonemes: String): IntArray = KokoroVocab.tokenIds(phonemes)

    /** Ids without the BOS/EOS pad — mirrors the intermediate `input_ids` list upstream. */
    fun ids(phonemes: String): IntArray = KokoroVocab.ids(phonemes)

    /**
     * Upstream `waterfall_last`, expressed over a phoneme string.
     *
     * Returns the number of characters to keep for the first chunk: the last hit of the
     * highest-priority punctuation class **at or before [limit]**, extended past any
     * immediately following closing quote.
     *
     * The `<= limit` bound is what upstream gets for free by only ever considering the
     * tokens it has already accumulated (which by construction already fit): its
     * `next_count - len(ps(tokens[:z])) <= 510` test constrains the *remainder*, while the
     * chunk itself can never exceed the window. In character space we must constrain the
     * chunk explicitly, otherwise the last terminator near the end of a long string would
     * be chosen and the emitted chunk would overflow the model context.
     *
     * Always returns a value in `1..min(limit, phonemes.length)`.
     */
    fun waterfallSplitIndex(
        phonemes: String,
        limit: Int = MAX_PHONEMES,
    ): Int {
        val bound = minOf(limit, phonemes.length)
        for (class_ in WATERFALL) {
            // Last index strictly below `bound`, so that `hit + 1 <= limit`.
            var hit = -1
            var i = bound - 1
            while (i >= 0) {
                if (phonemes[i] in class_) {
                    hit = i
                    break
                }
                i--
            }
            if (hit < 0) continue
            var z = hit + 1
            // Upstream tests the NEXT token's phonemes against `bumps`. Whitespace is a
            // property of the preceding token upstream, so skip blanks before probing.
            var probe = z
            while (probe < phonemes.length && phonemes[probe].isWhitespace()) probe++
            if (probe < phonemes.length && phonemes[probe] in BUMPS && probe + 1 <= limit) z = probe + 1
            return z
        }
        return bound
    }

    /**
     * Split a phoneme string into model-sized chunks following upstream chunking.
     *
     * Mirrors `en_tokenize`'s `next_pcount > 510` branch: repeatedly cut at the best
     * punctuation boundary until every chunk fits [limit].
     */
    fun chunk(
        phonemes: String,
        limit: Int = MAX_PHONEMES,
    ): List<String> {
        if (phonemes.isBlank()) return emptyList()
        if (phonemes.length <= limit) return listOf(phonemes)

        val out = ArrayList<String>()
        var rest = phonemes
        while (rest.length > limit) {
            val cut = waterfallSplitIndex(rest, limit)
            if (cut <= 0 || cut >= rest.length) {
                // Defensive: identical to the non-English upstream path, which hard-cuts
                // with `ps = ps[:510]` when no boundary is usable.
                out.add(rest.substring(0, limit))
                rest = rest.substring(limit)
            } else {
                out.add(rest.substring(0, cut))
                rest = rest.substring(cut)
            }
            rest = rest.trimStart()
        }
        if (rest.isNotEmpty()) out.add(rest)
        return out
    }
}
