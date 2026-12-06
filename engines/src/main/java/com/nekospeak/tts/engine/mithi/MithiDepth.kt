package com.nekospeak.tts.engine.mithi

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.*
import org.json.JSONObject

/** Publisher depth.bin contains per-row quantized weights and floating biases/scales. */
internal class MithiDepth(dir: File, val meta: JSONObject) {
    private class Mat(val bytes: ByteArray, parts: Map<String, JSONObject>) {
        val p = parts["q"] ?: parts.getValue("f")
        val shape = p.getJSONArray("shape")
        val rows = if (shape.length() == 1) 1 else shape.getInt(0)
        val cols = shape.getInt(shape.length() - 1)
        val off = p.getInt("offset")
        val quant = parts.containsKey("q")
        val input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val data = if (quant) null else FloatArray(rows * cols) { input.getFloat(off + 4 * it) }
        val scale =
            parts["s"]?.let { s ->
                FloatArray(rows) { input.getFloat(s.getInt("offset") + 4 * it) }
            }

        fun mv(x: FloatArray, b: Mat): FloatArray =
            FloatArray(rows) { r ->
                var sum = 0.0
                val pos = r * cols
                if (quant) {
                    for (c in 0 until cols) sum += bytes[off + pos + c] * x[c].toDouble()
                    sum *= scale!![r].toDouble()
                } else {
                    for (c in 0 until cols) sum += data!![pos + c] * x[c].toDouble()
                }
                (sum + b.data!![r]).toFloat()
            }

        fun add(x: FloatArray, row: Int) {
            require(row in 0 until rows)
            for (c in 0 until cols) x[c] +=
                if (quant) bytes[off + row * cols + c] * scale!![row] else data!![row * cols + c]
        }
    }

    private val heads: List<List<Mat>>
    private val inf = meta.getJSONObject("inference")

    init {
        val bin = File(dir, "depth.bin").readBytes()
        val ja = JSONObject(File(dir, "depth.json").readText()).getJSONArray("tensors")
        val ts =
            (0 until ja.length())
                .map(ja::getJSONObject)
                .groupBy { it.getString("name") }
                .mapValues { (_, parts) -> Mat(bin, parts.associateBy { it.getString("part") }) }
        heads =
            List(13) { k -> listOf("w1", "b1", "w2", "b2", "emb").map { ts.getValue("${it}_$k") } }
    }

    fun sampleCodes(
        acc: FloatArray,
        allowBreath: Boolean,
        prevPitch: Int,
        prevEnergy: Int,
        rng: Random,
    ): LongArray {
        val row = LongArray(13)
        for (k in row.indices) {
            val h = heads[k]
            var a =
                if (k in 2..8 && row[1] == 0L) {
                    if (k >= 4) meta.getInt("PITCH_NONE") else 0
                } else {
                    val x = h[0].mv(acc, h[1])
                    for (i in x.indices) {
                        val z = x[i].toDouble()
                        x[i] =
                            (0.5 * z * (1 + tanh(0.7978845608 * (z + 0.044715 * z * z * z))))
                                .toFloat()
                    }
                    val logits = h[2].mv(x, h[3])
                    val best = logits.indices.maxBy { logits[it] }
                    val temp = inf.getDouble(if (k in 1..3) "voicing_temp" else "writer_temp")
                    val c =
                        if (temp <= 0) best
                        else {
                            val p =
                                DoubleArray(logits.size) { exp((logits[it] - logits[best]) / temp) }
                            var u = rng.nextDouble() * p.sum()
                            p.indices.firstOrNull {
                                u -= p[it]
                                u <= 0
                            } ?: p.lastIndex
                        }
                    when (k) {
                        in 4..8 ->
                            ((if (k == 4) prevPitch else row[k - 1].toInt()) + c -
                                    meta.getInt("D_P"))
                                .coerceIn(0, meta.getInt("N_ST") - 1)
                        in 9..11 ->
                            ((if (k == 9) prevEnergy else row[k - 1].toInt()) + c -
                                    meta.getInt("D_E"))
                                .coerceIn(0, meta.getInt("N_E") - 1)
                        else -> c
                    }
                }
            if (k == 12 && !allowBreath) a = 0
            row[k] = a.toLong()
            h[4].add(acc, a)
        }
        return row
    }

    fun prosody(rows: List<LongArray>, dur: IntArray): Pair<FloatArray, FloatArray> {
        val f0 = FloatArray(2 * dur.sum())
        val en = FloatArray(f0.size)
        var offset = 0
        fun interp(p: DoubleArray, j: Int, n: Int): Double {
            val x = ((j + .5) * p.size / n - .5).coerceIn(0.0, p.lastIndex.toDouble())
            val i = x.toInt()
            return p[i] + (p[min(i + 1, p.lastIndex)] - p[i]) * (x - i)
        }
        for ((i, r) in rows.withIndex()) {
            val n = dur[i] * 2
            val e = DoubleArray(3) { meta.getDouble("E_LO") + meta.getDouble("E_STEP") * r[9 + it] }
            for (j in 0 until n) en[offset + j] = interp(e, j, n).toFloat()
            val a = min(n, r[2].toInt())
            val b = n - min(n, r[3].toInt())
            val kp = meta.getInt("K_PITCH")
            if ((0 until kp).none { r[4 + it] == meta.getInt("PITCH_NONE").toLong() }) {
                val p =
                    DoubleArray(kp) {
                        meta.getDouble("ST_LO") + meta.getDouble("ST_STEP") * r[4 + it]
                    }
                for (j in a until b) f0[offset + j] =
                    (100.0 *
                            2.0.pow(
                                (interp(p, j - a, b - a) + inf.optDouble("pitch_shift", 0.0)) / 12,
                            ))
                        .toFloat()
            }
            offset += n
        }
        return f0 to en
    }
}
