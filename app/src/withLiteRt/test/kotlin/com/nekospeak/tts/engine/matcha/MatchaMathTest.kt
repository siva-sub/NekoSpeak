package com.nekospeak.tts.engine.matcha

import org.junit.Assert.*
import org.junit.Test

class MatchaMathTest {
    @Test fun embedsBlanksAndMasksWithoutTruncating() {
        val table = FloatArray(178 * 192) { (it / 192).toFloat() }
        val result = MatchaMath.embed(intArrayOf(5, 9), table)
        assertEquals(5, result.mask.count { it == 1f })
        assertArrayEquals(floatArrayOf(0f, 5f, 0f, 9f, 0f, 0f), FloatArray(6) { result.embedding[it * 192] }, 0f)
    }

    @Test fun durationRegulationUsesRightSearchAndMasksPadding() {
        val mean = FloatArray(80 * 256) { (it % 256).toFloat() }
        val logs = FloatArray(256)
        val mask = FloatArray(256) { if (it < 5) 1f else 0f }
        val mel = requireNotNull(MatchaMath.regulate(mean, logs, mask, 1f))
        assertEquals(4, mel.length) // floor(5 * ceil(exp(0)) * .95)
        assertArrayEquals(floatArrayOf(0f, 1f, 2f, 3f, 0f), mel.mean.copyOfRange(0, 5), 0f)
        assertEquals(4, mel.mask.count { it == 1f })
        assertEquals(9, requireNotNull(MatchaMath.regulate(mean, logs, mask, .5f)).length)
    }

    @Test fun overflowRequestsASplitRatherThanClampingAudio() {
        assertNull(MatchaMath.regulate(FloatArray(80 * 256), FloatArray(256) { 4f }, FloatArray(256) { 1f }, 1f))
    }

    @Test fun recursiveChunkingPreservesEveryPhoneme() {
        val original = IntArray(901) { if (it % 17 == 0) 16 else 42 }
        val chunks = ArrayList<IntArray>()

        fun split(ids: IntArray) {
            if (ids.size <= MatchaMath.MAX_PHONEMES) {
                chunks.add(ids)
            } else {
                val (first, second) = MatchaMath.split(ids, 16)
                split(first)
                split(second)
            }
        }
        split(original)
        assertArrayEquals(original, chunks.flatMap { it.asIterable() }.toIntArray())
        assertTrue(chunks.all { it.isNotEmpty() && it.size <= 127 })
    }

    @Test fun timeEmbeddingMatchesSinCosOrigin() {
        val embedding = MatchaMath.timeEmbedding(0f)
        assertArrayEquals(FloatArray(80), embedding.copyOfRange(0, 80), 0f)
        assertArrayEquals(FloatArray(80) { 1f }, embedding.copyOfRange(80, 160), 0f)
        // sin(1000 * .1) / cos(1000 * .1), independently evaluated.
        val later = MatchaMath.timeEmbedding(.1f)
        assertEquals(-0.50636566f, later[0], 0.00001f)
        assertEquals(0.8623189f, later[80], 0.00001f)
    }

    @Test fun rejectsOversizedAndInvalidInputs() {
        assertThrows(IllegalArgumentException::class.java) { MatchaMath.embed(IntArray(128), FloatArray(178 * 192)) }
        assertThrows(IllegalArgumentException::class.java) { MatchaMath.embed(intArrayOf(-1), FloatArray(178 * 192)) }
        assertThrows(
            IllegalArgumentException::class.java,
        ) { MatchaMath.regulate(FloatArray(80 * 256), FloatArray(256), FloatArray(256), 0f) }
        assertThrows(IllegalArgumentException::class.java) {
            MatchaMath.regulate(FloatArray(80 * 256) { Float.NaN }, FloatArray(256), FloatArray(256), 1f)
        }
    }
}
