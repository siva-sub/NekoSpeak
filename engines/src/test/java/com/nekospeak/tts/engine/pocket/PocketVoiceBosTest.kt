package com.nekospeak.tts.engine.pocket

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class PocketVoiceBosTest {
    private fun fixture(
        type: String = "<f4",
        shape: String = "(1, 1, 1024)",
        value: Float = 1f,
    ): ByteArray {
        val header = "{'descr': '$type', 'fortran_order': False, 'shape': $shape, }\n".toByteArray()
        val b = ByteBuffer.allocate(10 + header.size + 4096).order(ByteOrder.LITTLE_ENDIAN)
        b.put(0x93.toByte())
            .put("NUMPY".toByteArray())
            .put(1)
            .put(0)
            .putShort(header.size.toShort())
            .put(header)
        repeat(1024) { b.putFloat(value) }
        return b.array()
    }

    @Test
    fun verifiesLearnedTokenShapeAndContent() {
        assertEquals(1024, parsePocketVoiceBos(fixture()).size)
        for (bad in
            listOf(
                fixture(">f4"),
                fixture(shape = "(1, 1024)"),
                fixture(value = Float.NaN),
                fixture().copyOf(40),
            )) assertTrue(runCatching { parsePocketVoiceBos(bad) }.isFailure)
    }
}
