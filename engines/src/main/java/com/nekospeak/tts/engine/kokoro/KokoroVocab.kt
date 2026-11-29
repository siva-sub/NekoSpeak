package com.nekospeak.tts.engine.kokoro

/**
 * Kokoro-82M **v1.0** phoneme -> token-id vocabulary.
 *
 * DO NOT HAND-EDIT. Generated from upstream by `scripts/g2p/gen_kokoro_vocab.py`.
 *
 * Ground truth (verified 2026-09-22):
 *   config : https://huggingface.co/hexgrad/Kokoro-82M/raw/main/config.json  ("vocab")
 *   kokoro : hexgrad/kokoro @ dfb907a02bba8152ca444717ca5d78747ccb4bec
 *   misaki : hexgrad/misaki @ fba1236595f2d2bf21d414ba6e57d25256afada3
 *
 * Contract notes that are easy to get wrong (each one audibly changes output):
 *
 *  1. `n_token` is 178, but only 114 characters actually have ids (range 1..177).
 *  2. Id 0 is NOT a character. It is the BOS/EOS pad that `KModel.forward` wraps
 *     around the mapped phonemes: `input_ids = [0, *ids, 0]`.
 *  3. Every key is a SINGLE character. Upstream maps phoneme-by-phoneme:
 *         input_ids = list(filter(lambda i: i is not None, map(self.vocab.get, phonemes)))
 *     so characters outside this table are **dropped**, never substituted or
 *     longest-match rewritten.
 *  4. This is the v1.0 table. The legacy v0.19 table ('$'=0, A=17, B=18, ...) is
 *     WRONG for `voices-v1.0.bin`: it shifts 76 of 177 ids, so every multilingual
 *     voice (ja/zh/es/fr/hi/it/pt) is fed the wrong embeddings.
 *  5. The maximal phoneme string length accepted by the model is 510
 *     (`context_length` 512 minus 2 pad slots).
 */
internal object KokoroVocab {
    /** Model `n_token` (embedding rows), not the number of usable characters. */
    const val N_TOKEN = 178

    /** BOS/EOS pad id used by `[0, *ids, 0]`. Absent from [vocab] by design. */
    const val PAD = 0

    /** Max phonemes handed to the model: 512 context - 2 pad slots. */
    const val MAX_PHONEMES = 510

    /** Verbatim `config.json` -> `vocab`, ids ascending. */
    val vocab: Map<String, Int> =
        mapOf(
            ";" to 1,
            ":" to 2,
            "," to 3,
            "." to 4,
            "!" to 5,
            "?" to 6,
            "\u2014" to 9,
            "\u2026" to 10,
            "\"" to 11,
            "(" to 12,
            ")" to 13,
            "\u201C" to 14,
            "\u201D" to 15,
            " " to 16,
            "\u0303" to 17,
            "\u02A3" to 18,
            "\u02A5" to 19,
            "\u02A6" to 20,
            "\u02A8" to 21,
            "\u1D5D" to 22,
            "\uAB67" to 23,
            "A" to 24,
            "I" to 25,
            "O" to 31,
            "Q" to 33,
            "S" to 35,
            "T" to 36,
            "W" to 39,
            "Y" to 41,
            "\u1D4A" to 42,
            "a" to 43,
            "b" to 44,
            "c" to 45,
            "d" to 46,
            "e" to 47,
            "f" to 48,
            "h" to 50,
            "i" to 51,
            "j" to 52,
            "k" to 53,
            "l" to 54,
            "m" to 55,
            "n" to 56,
            "o" to 57,
            "p" to 58,
            "q" to 59,
            "r" to 60,
            "s" to 61,
            "t" to 62,
            "u" to 63,
            "v" to 64,
            "w" to 65,
            "x" to 66,
            "y" to 67,
            "z" to 68,
            "\u0251" to 69,
            "\u0250" to 70,
            "\u0252" to 71,
            "\u00E6" to 72,
            "\u03B2" to 75,
            "\u0254" to 76,
            "\u0255" to 77,
            "\u00E7" to 78,
            "\u0256" to 80,
            "\u00F0" to 81,
            "\u02A4" to 82,
            "\u0259" to 83,
            "\u025A" to 85,
            "\u025B" to 86,
            "\u025C" to 87,
            "\u025F" to 90,
            "\u0261" to 92,
            "\u0265" to 99,
            "\u0268" to 101,
            "\u026A" to 102,
            "\u029D" to 103,
            "\u026F" to 110,
            "\u0270" to 111,
            "\u014B" to 112,
            "\u0273" to 113,
            "\u0272" to 114,
            "\u0274" to 115,
            "\u00F8" to 116,
            "\u0278" to 118,
            "\u03B8" to 119,
            "\u0153" to 120,
            "\u0279" to 123,
            "\u027E" to 125,
            "\u027B" to 126,
            "\u0281" to 128,
            "\u027D" to 129,
            "\u0282" to 130,
            "\u0283" to 131,
            "\u0288" to 132,
            "\u02A7" to 133,
            "\u028A" to 135,
            "\u028B" to 136,
            "\u028C" to 138,
            "\u0263" to 139,
            "\u0264" to 140,
            "\u03C7" to 142,
            "\u028E" to 143,
            "\u0292" to 147,
            "\u0294" to 148,
            "\u02C8" to 156,
            "\u02CC" to 157,
            "\u02D0" to 158,
            "\u02B0" to 162,
            "\u02B2" to 164,
            "\u2193" to 169,
            "\u2192" to 171,
            "\u2197" to 172,
            "\u2198" to 173,
            "\u1D7B" to 177,
        )

    /** Reverse map, used for tests and diagnostics. */
    val byId: Map<Int, String> = vocab.entries.associate { (k, i) -> i to k }

    /**
     * Upstream `KModel.forward` tokenisation: per-character lookup, unknown dropped.
     * Returns ids WITHOUT the BOS/EOS pad (see [withPads]).
     */
    fun ids(phonemes: String): IntArray {
        val out = IntArray(phonemes.length)
        var n = 0
        for (ch in phonemes) {
            val id = vocab[ch.toString()] ?: continue
            out[n++] = id
        }
        return out.copyOf(n)
    }

    /** Upstream `torch.LongTensor([[0, *input_ids, 0]])`. */
    fun withPads(ids: IntArray): IntArray {
        val out = IntArray(ids.size + 2)
        out[0] = PAD
        ids.copyInto(out, 1)
        out[out.size - 1] = PAD
        return out
    }

    /** Convenience: phoneme string -> padded id list, exactly as upstream feeds the model. */
    fun tokenIds(phonemes: String): IntArray = withPads(ids(phonemes))
}
