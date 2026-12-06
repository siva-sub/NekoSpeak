package com.nekospeak.tts.engine

import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class PcmCaptureTest {
    @Test
    fun finalReadCannotExceedModelSampleBudget() {
        val out = ByteArrayOutputStream()
        val n = capturePcm16(out, 1024, 10000, { true }, { 0 }, { it.size }, { _, _ -> }, 240000)
        assertEquals(240000, n)
        assertEquals(480000, out.size())
    }

    @Test
    fun timedStopWritesOnlyCapturedFramesInLittleEndian() {
        val bytes = ByteArrayOutputStream()
        var time = 0L
        var peak = 0f
        val count =
            capturePcm16(
                bytes,
                8,
                30,
                { true },
                { time },
                { buf ->
                    time += 10
                    buf[0] = Short.MIN_VALUE
                    buf[1] = 0x1234
                    2
                },
                { _, max -> peak = max },
            )
        assertEquals(6, count)
        assertEquals(1f, peak, 0f)
        assertArrayEquals(
            ByteArray(12) { byteArrayOf(0, -128, 52, 18)[it % 4] },
            bytes.toByteArray(),
        )
    }

    @Test
    fun cancelledCaptureDoesNotReadAndNegativeReadDoesNotSpin() {
        val out = ByteArrayOutputStream()
        assertEquals(
            0,
            capturePcm16(
                out,
                2,
                30,
                { false },
                { 0 },
                { error("read after cancellation") },
                { _, _ -> },
            ),
        )
        assertThrows(IOException::class.java) {
            capturePcm16(out, 2, 30, { true }, { 0 }, { -6 }, { _, _ -> })
        }
    }
}
