package com.nekospeak.tts.engine.pocket

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Fixed, pinned english_2026-04 conditioning token; reject a different bundle instead of speaking
 * nonsense.
 */
internal fun parsePocketVoiceBos(bytes: ByteArray): FloatArray {
    require(
        bytes.size > 10 &&
            bytes[0] == 0x93.toByte() &&
            String(bytes, 1, 5, Charsets.US_ASCII) == "NUMPY" &&
            bytes[6] == 1.toByte(),
    )
    val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val start = 10 + (b.getShort(8).toInt() and 65535)
    require(start <= bytes.size && bytes.size - start == 1024 * 4)
    val header = String(bytes, 10, start - 10, Charsets.US_ASCII)
    require("'<f4'" in header && "False" in header && "(1, 1, 1024)" in header)
    b.position(start)
    return FloatArray(1024) { b.float }.also { require(it.all(Float::isFinite)) }
}
