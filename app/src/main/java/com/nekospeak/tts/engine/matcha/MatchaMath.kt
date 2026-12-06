/*
 * Host math adapted from Google AI Edge MatchaSynthesizer (Apache-2.0),
 * litert-samples@bf92263bf81487ddeaf2d3ef5cc6d6caa9973f14.
 * Changes: explicit shape/finite checks; overflow is split, never truncated.
 */
package com.nekospeak.tts.engine.matcha

import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

/** Pure host operations for the pinned Matcha export, independent of Android/LiteRT. */
internal object MatchaMath {
    const val TEXT = 256
    const val MEL = 512
    const val CHANNELS = 192
    const val FEATURES = 80
    const val HOP = 256
    const val MAX_PHONEMES = (TEXT - 1) / 2

    data class TextInput(
        val embedding: FloatArray,
        val mask: FloatArray,
    )

    data class MelInput(
        val mean: FloatArray,
        val mask: FloatArray,
        val length: Int,
    )

    fun embed(
        phonemes: IntArray,
        table: FloatArray,
    ): TextInput {
        require(phonemes.isNotEmpty() && phonemes.size <= MAX_PHONEMES)
        require(table.size == 178 * CHANNELS)
        require(phonemes.all { it in 0 until 178 })
        val ids = IntArray(TEXT)
        phonemes.forEachIndexed { index, id -> ids[2 * index + 1] = id }
        val embedding = FloatArray(TEXT * CHANNELS)
        ids.forEachIndexed { index, id ->
            table.copyInto(embedding, index * CHANNELS, id * CHANNELS, (id + 1) * CHANNELS)
        }
        return TextInput(embedding, FloatArray(TEXT) { if (it < 2 * phonemes.size + 1) 1f else 0f })
    }

    /** Null means the caller must split and retry. Clamping loses the end of speech. */
    fun regulate(
        mu: FloatArray,
        logDurations: FloatArray,
        mask: FloatArray,
        speed: Float,
    ): MelInput? {
        require(mu.size == FEATURES * TEXT && logDurations.size == TEXT && mask.size == TEXT)
        require(speed.isFinite() && speed in 0.25f..4f)
        require(mu.all { it.isFinite() } && logDurations.all { it.isFinite() })
        val cumulative = FloatArray(TEXT)
        var total = 0f
        for (i in 0 until TEXT) {
            if (mask[i] > 0f) total += ceil(exp(logDurations[i])) * 0.95f / speed
            if (!total.isFinite() || total >= MEL + 1f) return null
            cumulative[i] = total
        }
        val length = total.toInt().coerceAtLeast(1)
        val mean = FloatArray(FEATURES * MEL)
        var phone = 0
        for (frame in 0 until length) {
            while (phone < TEXT - 1 && cumulative[phone] <= frame) phone++
            for (channel in 0 until FEATURES) mean[channel * MEL + frame] = mu[channel * TEXT + phone]
        }
        return MelInput(mean, FloatArray(MEL) { if (it < length) 1f else 0f }, length)
    }

    fun timeEmbedding(time: Float): FloatArray {
        require(time.isFinite())
        val result = FloatArray(160)
        val scale = -ln(10000.0) / 79
        for (i in 0 until 80) {
            val angle = 1000f * time * exp(i * scale).toFloat()
            result[i] = sin(angle)
            result[80 + i] = cos(angle)
        }
        return result
    }

    /** Prefer a word boundary but always preserve every ID in order. */
    fun split(
        phonemes: IntArray,
        spaceId: Int,
    ): Pair<IntArray, IntArray> {
        require(phonemes.size > 1) { "One phoneme exceeds the model's mel bucket" }
        val midpoint = phonemes.size / 2
        val boundary = (midpoint downTo 1).firstOrNull { phonemes[it] == spaceId } ?: midpoint
        return phonemes.copyOfRange(0, boundary) to phonemes.copyOfRange(boundary, phonemes.size)
    }
}
