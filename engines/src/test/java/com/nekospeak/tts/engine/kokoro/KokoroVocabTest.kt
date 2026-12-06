package com.nekospeak.tts.engine.kokoro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins [KokoroVocab] against upstream `hexgrad/Kokoro-82M` `config.json` -> `vocab`
 * (kokoro @ dfb907a0, misaki @ fba12365).
 *
 * This test exists because the app previously shipped the **legacy v0.19** table
 * (`'$'`=0, `A`=17, `B`=18, ...), which disagrees with the loaded
 * `voices-v1.0.bin` on 76 of 177 ids. That silently mis-embeds every multilingual
 * voice. If this test fails, do NOT "fix" the expectations — regenerate from
 * upstream config.json.
 */
class KokoroVocabTest {
    private val upstreamV1Vocab: Map<String, Int> =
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

    @Test
    fun vocabMatchesUpstreamV1Exactly() {
        assertEquals(114, upstreamV1Vocab.size)
        assertEquals(upstreamV1Vocab, KokoroVocab.vocab)
    }

    @Test
    fun nTokenIsEmbeddingRowsNotCharacterCount() {
        // n_token is 178 while only 114 characters have ids: the rest are unused rows.
        assertEquals(178, KokoroVocab.N_TOKEN)
        assertTrue(KokoroVocab.vocab.size < KokoroVocab.N_TOKEN)
    }

    @Test
    fun idZeroIsTheBosEosPadAndNotAVocabularyCharacter() {
        assertEquals(0, KokoroVocab.PAD)
        assertFalse(KokoroVocab.vocab.containsValue(0))
    }

    @Test
    fun everyKeyIsExactlyOneCharacter() {
        // Upstream maps phoneme-by-phoneme (`map(self.vocab.get, phonemes)`), so a
        // multi-character key could never match.
        KokoroVocab.vocab.keys.forEach { key ->
            assertEquals("key must be 1 char: '$key'", 1, key.length)
        }
    }

    @Test
    fun v1OnlyCharactersArePresent() {
        // These exist in v1.0 and were completely ABSENT from the legacy table.
        assertEquals(17, KokoroVocab.vocab["\u0303"]) // combining tilde
        assertEquals(18, KokoroVocab.vocab["\u02A3"]) // ʣ
        assertEquals(19, KokoroVocab.vocab["\u02A5"]) // ʥ
        assertEquals(20, KokoroVocab.vocab["\u02A6"]) // ʦ
        assertEquals(21, KokoroVocab.vocab["\u02A8"]) // ʨ
        assertEquals(42, KokoroVocab.vocab["\u1D4A"]) // ᵊ
        assertEquals(24, KokoroVocab.vocab["A"])
        assertEquals(43, KokoroVocab.vocab["a"])
    }

    @Test
    fun legacyOnlyEntriesAreGone() {
        // Removing these is what shifts the ids; keeping them is the bug.
        listOf("$", "\u00A1", "\u00BF", "\u00AB", "\u00BB", "B", "C", "D", "E", "G", "H", "Z")
            .forEach { legacy ->
                assertFalse(
                    "legacy-only entry '$legacy' must not be in the v1.0 table",
                    KokoroVocab.vocab.containsKey(legacy),
                )
            }
    }

    @Test
    fun unknownCharactersAreDroppedNotSubstituted() {
        // Upstream: filter(lambda i: i is not None, map(self.vocab.get, phonemes))
        assertEquals(listOf(43, 44), KokoroVocab.ids("ab").toList())
        // 'B' (uppercase) is not in the v1.0 table, so it disappears rather than
        // being remapped to some other phoneme.
        assertEquals(listOf(43), KokoroVocab.ids("aB").toList())
    }

    @Test
    fun tokensAreWrappedWithBosAndEosPads() {
        // Upstream: torch.LongTensor([[0, *input_ids, 0]])
        assertEquals(listOf(0, 43, 44, 0), KokoroVocab.tokenIds("ab").toList())
    }

    @Test
    fun maxPhonemesIsContextMinusTwoPads() {
        assertEquals(510, KokoroVocab.MAX_PHONEMES)
    }
}
