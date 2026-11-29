package com.nekospeak.tts.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class Pcm16Test {
    @Test
    fun writesSignedLittleEndianWithoutMutatingInput() {
        val input = floatArrayOf(-1f, 0f, 1f)
        assertArrayEquals(byteArrayOf(1, -128, 0, 0, -1, 127), Pcm16.encode(input, false))
        assertArrayEquals(input, floatArrayOf(-1f, 0f, 1f), 0f)
    }

    @Test
    fun quietTailDoesNotDependOnCodecCallbackSize() {
        val pcm =
            FloatArray(72000) { i ->
                (kotlin.math.sin(i * 2 * Math.PI * 7100 / 24000) * (if (i < 24000) .4 else .001))
                    .toFloat()
            }
        val expected = Pcm16.encode(pcm, false)
        for (n in listOf(480, 1920, 4096, 1920 * 16)) {
            val out = java.io.ByteArrayOutputStream()
            var i = 0
            while (i < pcm.size) {
                out.write(Pcm16.encode(pcm.copyOfRange(i, minOf(i + n, pcm.size)), true))
                i += n
            }
            assertArrayEquals(expected, out.toByteArray())
        }
    }

    @Test
    fun normalizationPreservesSilenceQuietSpeechAndDecoderResidue() {
        assertArrayEquals(byteArrayOf(0, 0), Pcm16.encode(floatArrayOf(0f), true))
        for (amp in listOf(0.1f, 0.001f, 0.0001f)) {
            val block = FloatArray(240) { if (it % 2 == 0) amp else -amp }
            assertArrayEquals(Pcm16.encode(block, false), Pcm16.encode(block, true))
        }
        assertArrayEquals(
            Pcm16.encode(floatArrayOf(.95f), false),
            Pcm16.encode(floatArrayOf(1.7f), true),
        )
    }
}
