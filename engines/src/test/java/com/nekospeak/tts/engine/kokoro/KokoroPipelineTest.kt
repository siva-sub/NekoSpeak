package com.nekospeak.tts.engine.kokoro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the Kokoro frontend rules that sit between misaki G2P and the ONNX graph
 * (kokoro @ dfb907a0 — `kokoro/pipeline.py`, `kokoro/model.py`).
 */
class KokoroPipelineTest {
    /**
     * Upstream: `return model(ps, pack[len(ps)-1], speed, return_output=True)`.
     *
     * The engine used `tokens.size` for this index before this port, which selects a
     * different prosody row as soon as the token count differs from the phoneme length.
     */
    @Test
    fun styleRowIsPhonemeLengthMinusOne() {
        assertEquals(0, KokoroPipeline.styleRowFor(phonemeLength = 1, numVectors = 510))
        assertEquals(15, KokoroPipeline.styleRowFor(phonemeLength = 16, numVectors = 510))
        assertEquals(509, KokoroPipeline.styleRowFor(phonemeLength = 510, numVectors = 510))
    }

    @Test
    fun styleRowClampsInsteadOfThrowing() {
        // Upstream would IndexError on an empty string; our sentence splitting can hand
        // us short strings, so clamp instead.
        assertEquals(0, KokoroPipeline.styleRowFor(phonemeLength = 0, numVectors = 510))
        assertEquals(509, KokoroPipeline.styleRowFor(phonemeLength = 9000, numVectors = 510))
    }

    @Test
    fun styleRowUsesPhonemeLengthNotTokenCount() {
        // 'Z' (uppercase) has no id in the v1.0 table; it is dropped from the token
        // stream but still counts toward the style row upstream.
        val phonemes = "hZZ"
        val tokens = KokoroVocab.ids(phonemes)

        assertEquals("two characters dropped", 1, tokens.size)
        assertEquals(2, KokoroPipeline.styleRowFor(phonemes.length, numVectors = 510))
        assertTrue("style row must not equal tokens.size here", tokens.size != 2)
    }

    @Test
    fun shortPhonemeStringsAreOneChunk() {
        assertEquals(listOf("həlˈoʊ"), KokoroPipeline.chunk("həlˈoʊ"))
    }

    @Test
    fun longPhonemeStringsSplitAtPunctuationAndLoseNothing() {
        val ps = (1..20).map { "ðɪs ɪz sˈɛntəns nˈʌmbɚ $it." }.joinToString(" ")
        assertTrue("test needs > 510 phonemes, got ${ps.length}", ps.length > KokoroVocab.MAX_PHONEMES)

        val chunks = KokoroPipeline.chunk(ps)
        assertTrue("expected multiple chunks, got ${chunks.size}", chunks.size > 1)
        chunks.forEach { assertTrue("chunk too long: ${it.length}", it.length <= KokoroVocab.MAX_PHONEMES) }
        // Upstream chunking is a pure split at punctuation, so nothing may be lost.
        assertEquals(ps.replace(" ", ""), chunks.joinToString(" ").replace(" ", ""))
        chunks.dropLast(1).forEach {
            assertTrue("non-final chunk must end at a terminator: '$it'", it.trimEnd().endsWith("."))
        }
    }

    @Test
    fun waterfallSplitKeepsClosingQuoteWithSentence() {
        // Upstream `bumps = [')', '”']`: when a closing quote follows the chosen
        // terminator the cut extends past it. The blank between them is skipped because
        // upstream carries whitespace on the preceding token.
        val prefix = "a".repeat(500)
        val ps = "$prefix. ” ${"b".repeat(60)}"

        val idx = KokoroPipeline.waterfallSplitIndex(ps, limit = KokoroVocab.MAX_PHONEMES)

        // '.' at 500, blank at 501, '”' at 502 -> cut after the quote.
        assertEquals(503, idx)
        assertTrue("chunk must end with the closing quote", ps.substring(0, idx).endsWith(". ”"))
    }

    @Test
    fun waterfallPrefersSentenceTerminatorsOverCommas() {
        // Upstream tries '!.?…' before ':;' before ',—'.
        val ps = "${"a".repeat(200)}, ${"b".repeat(200)}. ${"c".repeat(200)}"
        val idx = KokoroPipeline.waterfallSplitIndex(ps, limit = KokoroVocab.MAX_PHONEMES)
        // The '.' is later than the ',' and still leaves the tail within the limit.
        assertTrue("expected the period split, got $idx", idx > 402)
        assertTrue(ps.substring(0, idx).endsWith("."))
    }

    @Test
    fun chunkHardCutsWhenNoPunctuationExists() {
        val ps = "a".repeat(1200)
        val chunks = KokoroPipeline.chunk(ps)
        assertEquals(3, chunks.size)
        chunks.forEach { assertTrue(it.length <= KokoroVocab.MAX_PHONEMES) }
        assertEquals(ps, chunks.joinToString(""))
    }

    @Test
    fun tokenIdsMatchUpstreamBosEosWrapping() {
        assertEquals(listOf(0, 50, 46, 0), KokoroPipeline.tokenIds("hd").toList())
    }
}
