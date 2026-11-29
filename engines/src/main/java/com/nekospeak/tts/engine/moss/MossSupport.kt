package com.nekospeak.tts.engine.moss

import android.util.Log
import java.io.File
import java.io.RandomAccessFile

/**
 * Minimal SentencePiece unigram tokenizer for MOSS-TTS-Nano.
 *
 * Parses the same protobuf `tokenizer.model` format as PocketTokenizer but takes
 * an explicit absolute path (MOSS ships its tokenizer at
 * `moss/MOSS-TTS-Nano-100M-ONNX/tokenizer.model`).
 *
 * Tokenization: greedy longest-match unigram over the parsed vocabulary, which is
 * sufficient for the autoregressive TTS input. Byte-fallback / control tokens are
 * skipped. This mirrors the essential behavior of PocketTokenizer.tokenize without
 * the text-preprocessing hooks (MOSS does its own normalization upstream via
 * WeTextProcessing, which is Python-only; we accept slightly lower zh numeric
 * accuracy as a documented trade-off).
 */
class MossTokenizer(
    private val modelPath: String,
) {
    companion object {
        private const val TAG = "MossTokenizer"
    }

    private data class Piece(
        val token: String,
        val score: Float,
        val id: Int,
    )

    // id -> Piece; vocabulary (string) -> Piece
    private val byId = HashMap<Int, Piece>()
    private val byToken = HashMap<String, Piece>()
    private val maxPieceLen: Int
    private var unkId = 0

    @Volatile private var loaded = false

    init {
        try {
            parseProtobuf(File(modelPath).readBytes())
            loaded = true
            Log.i(TAG, "Loaded SentencePiece: ${byId.size} pieces")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse tokenizer at $modelPath", e)
        }
        // Single assignment so the val stays immutable after construction.
        maxPieceLen = if (loaded) byToken.keys.maxOfOrNull { it.length } ?: 1 else 1
        Log.i(TAG, "Tokenizer maxPieceLen=$maxPieceLen")
    }

    fun encode(text: String): List<Int> {
        if (!loaded) return emptyList()
        // Greedy longest-match over the (normalized) input. SentencePiece uses U+2581 as
        // word boundary; MOSS encode adds it implicitly. We do a simple whitespace-split
        // + boundary-prefix to approximate.
        val pieces = ArrayList<Int>(text.length)
        val words = text.split(' ').filter { it.isNotEmpty() }
        for ((wi, w) in words.withIndex()) {
            val s = if (wi == 0) "▁$w" else "▁$w"
            var i = 0
            while (i < s.length) {
                var matched: Piece? = null
                val maxLen = minOf(maxPieceLen, s.length - i)
                for (len in maxLen downTo 1) {
                    val sub = s.substring(i, i + len)
                    val p = byToken[sub]
                    if (p != null) {
                        matched = p
                        break
                    }
                }
                if (matched != null) {
                    pieces.add(matched.id)
                    i += matched.token.length
                } else {
                    pieces.add(unkId)
                    i++
                } // unknown char -> unk
            }
        }
        return pieces
    }

    // ---- Protobuf parsing (SentencePiece ModelProto) ----
    // Same wire format as PocketTokenizer: field 1 (repeated pieces) with sub-fields
    // 1=piece(string), 2=score(float), 3=type(int enum).
    private fun parseProtobuf(data: ByteArray) {
        var pos = 0
        var tokenId = 0
        while (pos < data.size) {
            val (tag, p1) = readVarint(data, pos)
            pos = p1
            val fieldNo = tag ushr 3
            val wire = tag and 0x07
            if (fieldNo == 1 && wire == 2) {
                val (len, p2) = readVarint(data, pos)
                pos = p2
                val end = pos + len
                if (end > data.size) break
                val piece = parsePiece(data, pos, end, tokenId)
                if (piece != null) {
                    byId[tokenId] = piece
                    byToken[piece.token] = piece
                    if (piece.token == "<unk>") unkId = tokenId
                }
                tokenId++
                pos = end
            } else {
                pos = skipField(data, pos, wire)
            }
        }
    }

    private fun parsePiece(
        data: ByteArray,
        start: Int,
        end: Int,
        tokenId: Int,
    ): Piece? {
        var pos = start
        var token: String? = null
        var score = 0f
        var type = 1
        while (pos < end) {
            val (tag, p1) = readVarint(data, pos)
            pos = p1
            val fieldNo = tag ushr 3
            val wire = tag and 0x07
            when (fieldNo) {
                1 -> {
                    if (wire == 2) {
                        val (len, p2) = readVarint(data, pos)
                        pos = p2
                        val sEnd = pos + len
                        token = String(data, pos, len, Charsets.UTF_8)
                        pos = sEnd
                    }
                }

                2 -> {
                    if (wire == 5) {
                        val bits =
                            (data[pos].toInt() and 0xFF) or
                                ((data[pos + 1].toInt() and 0xFF) shl 8) or
                                ((data[pos + 2].toInt() and 0xFF) shl 16) or
                                ((data[pos + 3].toInt() and 0xFF) shl 24)
                        score = java.lang.Float.intBitsToFloat(bits)
                        pos += 4
                    }
                }

                3 -> {
                    if (wire == 0) {
                        val (v, p2) = readVarint(data, pos)
                        pos = p2
                        type = v
                    }
                }

                else -> {
                    pos = skipField(data, pos, wire)
                }
            }
        }
        val t = token ?: return null
        return Piece(t, score, tokenId)
    }

    private fun readVarint(
        data: ByteArray,
        start: Int,
    ): Pair<Int, Int> {
        var result = 0
        var shift = 0
        var pos = start
        while (pos < data.size) {
            val b = data[pos].toInt()
            pos++
            result = result or ((b and 0x7F) shl shift)
            if (b and 0x80 == 0) break
            shift += 7
        }
        return result to pos
    }

    private fun skipField(
        data: ByteArray,
        pos: Int,
        wire: Int,
    ): Int =
        when (wire) {
            0 -> {
                val (_, p) = readVarint(data, pos)
                p
            }

            1 -> {
                pos + 8
            }

            2 -> {
                val (len, p) = readVarint(data, pos)
                p + len
            }

            5 -> {
                pos + 4
            }

            else -> {
                pos + 1
            }
        }
}

/** Minimal WAV loader: returns mono float32 samples at [targetSampleRate]. */
object MossAudioUtils {
    fun loadWavMono(
        file: File,
        targetSampleRate: Int,
    ): FloatArray? {
        return try {
            val raf = RandomAccessFile(file, "r")
            val bytes =
                ByteArray(raf.length().toInt()).also {
                    raf.readFully(it)
                    raf.close()
                }
            if (bytes.size < 12 || String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
            var off = 12
            var sampleRate = 44100
            var channels = 1
            var bits = 16
            var dataOff = -1
            var dataLen = 0
            while (off < bytes.size - 8) {
                val cid = String(bytes, off, 4)
                val sz = leInt(bytes, off + 4)
                when (cid) {
                    "fmt " -> {
                        channels = leShort(bytes, off + 10)
                        sampleRate = leInt(bytes, off + 12)
                        bits = leShort(bytes, off + 22)
                    }

                    "data" -> {
                        dataOff = off + 8
                        dataLen = sz
                        break
                    }
                }
                off += 8 + sz + (sz and 1)
            }
            if (dataOff < 0) return null
            val bps = bits / 8
            val n = dataLen / (bps * channels)
            var samples =
                FloatArray(n) { i ->
                    val base = dataOff + i * bps * channels
                    when (bits) {
                        16 -> ((bytes[base + 1].toInt() shl 8) or (bytes[base].toInt() and 0xFF)).toShort() / 32768f
                        8 -> (bytes[base].toInt() and 0xFF - 128) / 128f
                        else -> 0f
                    }
                }
            if (sampleRate != targetSampleRate) samples = resample(samples, sampleRate, targetSampleRate)
            samples
        } catch (e: Exception) {
            Log.w("MossAudioUtils", "WAV load failed: ${file.name}", e)
            null
        }
    }

    private fun leInt(
        b: ByteArray,
        o: Int,
    ) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
        ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)

    private fun leShort(
        b: ByteArray,
        o: Int,
    ) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt()) shl 8)

    private fun resample(
        s: FloatArray,
        from: Int,
        to: Int,
    ): FloatArray {
        if (from == to || s.isEmpty()) return s
        val ratio = from.toDouble() / to
        val outLen = (s.size / ratio).toInt()
        val out = FloatArray(outLen)
        for (i in out.indices) {
            val p = i * ratio
            val idx = p.toInt()
            val frac = (p - idx).toFloat()
            out[i] = if (idx + 1 < s.size) s[idx] * (1 - frac) + s[idx + 1] * frac else s[idx.coerceIn(0, s.lastIndex)]
        }
        return out
    }
}
