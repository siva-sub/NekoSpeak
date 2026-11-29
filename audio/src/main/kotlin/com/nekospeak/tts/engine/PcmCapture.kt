package com.nekospeak.tts.engine

import java.io.IOException
import java.io.OutputStream
import kotlin.math.abs

/** Copy microphone frames as little-endian PCM16; the caller owns the stream and microphone. */
fun capturePcm16(
    output: OutputStream,
    bufferSize: Int,
    maxDurationMs: Long,
    recording: () -> Boolean,
    elapsedMs: () -> Long,
    read: (ShortArray) -> Int,
    progress: (Long, Float) -> Unit,
    maxSamples: Int = Int.MAX_VALUE,
): Int {
    val samples = ShortArray(bufferSize)
    val bytes = ByteArray(samples.size * 2)
    var total = 0
    while (recording() && total < maxSamples) {
        val n = read(samples)
        if (n < 0 || n > samples.size) throw IOException("Microphone read failed ($n)")
        val count = minOf(n, maxSamples - total)
        val duration = elapsedMs()
        if (count > 0) {
            var peak = 0
            for (i in 0 until count) {
                val sample = samples[i].toInt()
                bytes[2 * i] = sample.toByte()
                bytes[2 * i + 1] = (sample shr 8).toByte()
                peak = maxOf(peak, abs(sample))
            }
            output.write(bytes, 0, 2 * count)
            total += count
            progress(duration, peak / 32768f)
        }
        if (duration >= maxDurationMs) break
    }
    return total
}
