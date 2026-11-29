package com.nekospeak.tts.engine.mithi

import android.icu.lang.UCharacter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import java.util.Locale

/** Pinned IndicBERT unigram model: remap pieces only after per-word segmentation. */
internal class MithiEdgePieces(dir: File) {
    private data class Token(val id: Int, val score: Float)

    private val vocab = HashMap<String, Token>()
    private val remap: LongArray
    private var unk = 1
    private var minimum = 0f
    private var longest = 1

    private fun ByteBuffer.uint(): Int {
        var a = 0
        for (s in 0..28 step 7) {
            val b = get().toInt() and 255
            a = a or ((b and 127) shl s)
            if (b < 128) return a
        }
        error("Invalid protobuf integer")
    }

    private fun ByteBuffer.skipField(tag: Int) {
        when (tag and 7) {
            0 -> uint()
            1 -> position(position() + 8)
            2 -> {
                val n = uint()
                position(position() + n)
            }
            5 -> position(position() + 4)
            else -> error("Invalid protobuf field")
        }
    }

    init {
        val bytes = File(dir, "spiece.model").readBytes()
        val input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var id = 0
        while (input.hasRemaining()) {
            val tag = input.uint()
            if (tag != 10) {
                input.skipField(tag)
                continue
            }
            val len = input.uint()
            val end = input.position() + len
            require(end <= input.limit())
            var text = ""
            var score = 0f
            var type = 1
            while (input.position() < end) {
                val k = input.uint()
                when (k) {
                    10 -> {
                        val n = input.uint()
                        text = String(bytes, input.position(), n, Charsets.UTF_8)
                        input.position(input.position() + n)
                    }
                    21 -> score = input.float
                    24 -> type = input.uint()
                    else -> input.skipField(k)
                }
            }
            if (type == 2) unk = id
            if (type == 1 || type == 4) {
                vocab[text] = Token(id, score)
                minimum = minOf(minimum, score)
                longest = maxOf(longest, text.length)
            }
            id++
        }
        val npy = File(dir, "old2new.npy").readBytes()
        val buf = ByteBuffer.wrap(npy).order(ByteOrder.LITTLE_ENDIAN)
        require(npy[0] == 0x93.toByte() && npy[6].toInt() == 1)
        val len = buf.getShort(8).toInt() and 65535
        require(String(npy, 10, len, Charsets.US_ASCII).contains("<i8"))
        buf.position(10 + len)
        remap = LongArray(buf.remaining() / 8) { buf.long }
        require(remap.size == id)
    }

    fun encode(words: List<String>): Pair<LongArray, IntArray> {
        val ids = mutableListOf(remap[2])
        val owners = mutableListOf(-1)
        for ((owner, word) in words.withIndex()) {
            val stripped =
                Normalizer.normalize(word, Normalizer.Form.NFKD)
                    .filter { UCharacter.getCombiningClass(it.code) == 0 }
                    .lowercase(Locale.ROOT)
            val w = "▁" + Normalizer.normalize(stripped, Normalizer.Form.NFKC)
            val scores = FloatArray(w.length + 1) { Float.NEGATIVE_INFINITY }
            scores[0] = 0f
            val prev = IntArray(scores.size)
            val codes = IntArray(scores.size) { unk }
            for (i in w.indices) {
                if (!scores[i].isFinite()) continue
                var single = false
                for (j in i + 1..minOf(w.length, i + longest)) {
                    val t = vocab[w.substring(i, j)] ?: continue
                    if (j == i + 1) single = true
                    val sc = scores[i] + t.score
                    if (sc > scores[j]) {
                        scores[j] = sc
                        prev[j] = i
                        codes[j] = t.id
                    }
                }
                if (!single && scores[i] + minimum - 10 > scores[i + 1]) {
                    scores[i + 1] = scores[i] + minimum - 10
                    prev[i + 1] = i
                    codes[i + 1] = unk
                }
            }
            val tmp = mutableListOf<Int>()
            var p = w.length
            while (p > 0) {
                tmp += codes[p]
                p = prev[p]
            }
            var last = -1
            for (t in tmp.asReversed()) {
                if (t != unk || last != unk) {
                    ids += remap[t]
                    owners += owner
                }
                last = t
            }
        }
        ids += remap[3]
        owners += -1
        return ids.toLongArray() to owners.toIntArray()
    }
}
