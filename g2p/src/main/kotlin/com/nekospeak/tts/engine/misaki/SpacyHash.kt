package com.nekospeak.tts.engine.misaki

/**
 * The two hashing primitives spaCy/thinc use to key the `en_core_web_sm` tok2vec
 * embedding tables. Both are ports of upstream C, verified against executed upstream
 * output — reproducing them from source rather than approximating them is what makes the
 * on-device POS tags identical to the Python pipeline.
 *
 * 1. [murmur64a] — `spacy.strings.hash_string`: `MurmurHash64A(utf8_bytes, len, seed=1)`.
 *    `doc.to_array(["NORM","PREFIX","SUFFIX","SHAPE"])` returns this 64-bit hash of the
 *    attribute string (unless the string is in spaCy's SYMBOLS LUT, handled by [PosTagger]).
 * 2. [thincHashUint64] — `thinc.backends.numpy_ops.MurmurHash3_x86_128_uint64`. Despite the
 *    name it is NOT MurmurHash3: it is a fixed 8-byte-length finalizer over the 64-bit key
 *    returning four `uint32` bucket indices (the "hash the key 4 times" trick).
 */
internal object SpacyHash {
    /** `spacy.strings.hash_string` -> MurmurHash64A(bytes, seed = 1). */
    fun murmur64aUtf8(s: String): Long = murmur64a(s.toByteArray(Charsets.UTF_8), 1)

    /** MurmurHash64A (MurmurHash2, 64-bit), matching `murmurhash.mrmr.hash64`. */
    fun murmur64a(
        data: ByteArray,
        seed: Int,
    ): Long {
        val m = -0x395b586ca42e166bL // 0xc6a4a7935bd1e995
        val r = 47
        val len = data.size
        var h = seed.toLong() xor (len.toLong() * m)
        val nblocks = len shr 3
        var off = 0
        repeat(nblocks) {
            var k = readLongLE(data, off)
            k *= m
            k = k xor (k ushr r)
            k *= m
            h = h xor k
            h *= m
            off += 8
        }
        val tl = len and 7
        if (tl >= 7) h = h xor (ub(data[off + 6]).toLong() shl 48)
        if (tl >= 6) h = h xor (ub(data[off + 5]).toLong() shl 40)
        if (tl >= 5) h = h xor (ub(data[off + 4]).toLong() shl 32)
        if (tl >= 4) h = h xor (ub(data[off + 3]).toLong() shl 24)
        if (tl >= 3) h = h xor (ub(data[off + 2]).toLong() shl 16)
        if (tl >= 2) h = h xor (ub(data[off + 1]).toLong() shl 8)
        if (tl >= 1) {
            h = h xor ub(data[off]).toLong()
            h *= m
        }
        h = h xor (h ushr r)
        h *= m
        h = h xor (h ushr r)
        return h
    }

    /** `thinc.backends.numpy_ops.MurmurHash3_x86_128_uint64`: 4 little-endian `uint32` buckets. */
    fun thincHashUint64(
        value: Long,
        seed: Int,
    ): IntArray {
        var h1 = value
        h1 *= -0x783c846eeebdac2bL // 0x87c37b91114253d5
        h1 = (h1 shl 31) or (h1 ushr 33)
        h1 *= 0x4cf5ad432745937fL
        h1 = h1 xor seed.toLong()
        h1 = h1 xor 8L
        var h2 = seed.toLong() xor 8L
        h1 += h2
        h2 += h1
        h1 = h1 xor (h1 ushr 33)
        h1 *= -0x00ae502812aa7333L // 0xff51afd7ed558ccd
        h1 = h1 xor (h1 ushr 33)
        h1 *= -0x3b314601e57a13adL // 0xc4ceb9fe1a85ec53
        h1 = h1 xor (h1 ushr 33)
        h2 = h2 xor (h2 ushr 33)
        h2 *= -0x00ae502812aa7333L
        h2 = h2 xor (h2 ushr 33)
        h2 *= -0x3b314601e57a13adL
        h2 = h2 xor (h2 ushr 33)
        h1 += h2
        h2 += h1
        return intArrayOf(
            (h1 and 0xffffffffL).toInt(),
            (h1 ushr 32).toInt(),
            (h2 and 0xffffffffL).toInt(),
            (h2 ushr 32).toInt(),
        )
    }

    /** Unsigned 32-bit value of a bucket index, used for the `% nV` table modulo. */
    fun unsignedInt(v: Int): Long = v.toLong() and 0xffffffffL

    private fun ub(b: Byte): Int = b.toInt() and 0xff

    private fun readLongLE(
        data: ByteArray,
        off: Int,
    ): Long {
        var v = 0L
        for (i in 0 until 8) {
            v = v or (ub(data[off + i]).toLong() shl (8 * i))
        }
        return v
    }
}
