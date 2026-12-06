package com.nekospeak.tts.engine

import kotlin.math.abs
import kotlin.math.roundToInt

/** The reader callback expects mono signed PCM16 in little-endian byte order. */
object Pcm16 {
    fun encode(samples: FloatArray, normalize: Boolean): ByteArray =
        floatToPcm16(if (normalize) normalizeAudio(samples) else samples)

    /**
     * Performs peak normalization on a block of samples to avoid clipping and maintain a consistent
     * volume level.
     */
    private fun normalizeAudio(samples: FloatArray): FloatArray {
        var maxVal = 0.0f
        for (sample in samples) {
            val absVal = abs(sample)
            if (absVal > maxVal) {
                maxVal = absVal
            }
        }

        if (maxVal < 1e-5f) {
            return samples
        }

        // Peak normalize to a target level, e.g. 0.95 (95% of maximum amplitude)
        val targetPeak = 0.95f
        if (
            maxVal > 1.0f
        ) { // Limit clipping; never turn a quiet decoder tail into a full-volume whistle.
            val scale = targetPeak / maxVal
            val normalized = FloatArray(samples.size)
            for (i in samples.indices) {
                normalized[i] = (samples[i] * scale).coerceIn(-1.0f, 1.0f)
            }
            return normalized
        }
        return samples
    }

    private fun floatToPcm16(samples: FloatArray): ByteArray {
        val bytes = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            // Scale and coerce
            val sample = (samples[i] * 32767.0f).roundToInt().coerceIn(-32768, 32767)
            bytes[i * 2] = (sample and 0xFF).toByte()
            bytes[i * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
        }
        return bytes
    }
}
