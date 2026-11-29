package com.nekospeak.tts.engine.mithi

import java.io.*
import java.nio.*
import org.json.*

/** Only read named BF16 tensor data from the original pinned safe, non-executable checkpoints. */
internal class FlashConditioning(private val dir: File) {
    private class Safe(file: File) : Closeable {
        val f = RandomAccessFile(file, "r")
        val header: JSONObject
        val start: Long

        init {
            val len = java.lang.Long.reverseBytes(f.readLong())
            require(len in 1..1_000_000)
            val raw = ByteArray(len.toInt())
            f.readFully(raw)
            header = JSONObject(String(raw, Charsets.UTF_8))
            start = 8 + len
        }

        fun floats(key: String, offset: Int = 0, count: Int? = null): FloatArray {
            val t = header.getJSONObject(key)
            require(t.getString("dtype") == "BF16")
            val span = t.getJSONArray("data_offsets")
            val n = count ?: ((span.getLong(1) - span.getLong(0)) / 2).toInt()
            require(2L * (offset + n) <= span.getLong(1) - span.getLong(0))
            f.seek(start + span.getLong(0) + 2L * offset)
            val bytes = ByteArray(n * 2)
            f.readFully(bytes)
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return FloatArray(n) { Float.fromBits(b.short.toInt() shl 16) }
        }

        override fun close() = f.close()
    }

    fun style(voice: String, length: Int): FloatArray =
        Safe(File(dir, "voices.safetensors")).use {
            it.floats(voice, (length.coerceIn(1, 510) - 1) * 256, 128)
        }

    fun depth(out: File, config: JSONObject): Pair<JSONObject, MithiDepth> {
        val meta =
            JSONObject(
                    """{"name":"mithi-v2-flash","version":"1.0.0","sample_rate":24000,"languages":["hi","en","bn","gu","kn","ml","mr","or","pa","ta","te"],"writer_langs":["hi","en","bn","gu","kn","ml","mr","or","pa","ta","te","as"],"voices":["satvik","charvi","ahana","vaidehi","malini","jahnavi","anirban","nakul","vasant","siddhant"],"inference":{"writer_temp":0.7,"writer_top_p":1,"voicing_temp":0,"edge_max":2,"pitch_shift":0.6,"seed":0,"max_phonemes_per_piece":400},"pause_ids":[1,2,3,4,5,6,9,10,16],"breath_id":7,"names":["dur","voiced","uv0","uv1","d1","d2","d3","d4","d5","f1","f2","f3","breath"],"D_P":80,"D_E":64,"REF_P":20,"REF_E":24,"PITCH_NONE":81,"N_ST":81,"N_E":65,"ST_LO":-10,"ST_STEP":0.5,"E_LO":-6,"E_STEP":0.25,"K_PITCH":5}""",
                )
                .put("inference", config.getJSONObject("inference"))
        val desc = JSONArray()
        var offset = 0
        Safe(File(dir, "writer.safetensors")).use { writer ->
            File(out, "depth.bin").outputStream().buffered().use { stream ->
                for (k in 0 until 13) for ((label, key) in
                    listOf(
                        "w1" to "depth.$k.0.weight",
                        "b1" to "depth.$k.0.bias",
                        "w2" to "depth.$k.2.weight",
                        "b2" to "depth.$k.2.bias",
                        "emb" to "code_emb.$k.weight",
                    )) {
                    val data = writer.floats(key)
                    val buf = ByteBuffer.allocate(4 * data.size).order(ByteOrder.LITTLE_ENDIAN)
                    buf.asFloatBuffer().put(data)
                    stream.write(buf.array())
                    desc.put(
                        JSONObject()
                            .put("name", "${label}_$k")
                            .put("part", "f")
                            .put("offset", offset)
                            .put("shape", writer.header.getJSONObject(key).getJSONArray("shape")),
                    )
                    offset += 4 * data.size
                }
            }
        }
        File(out, "depth.json").writeText(JSONObject().put("tensors", desc).toString())
        return meta to MithiDepth(out, meta)
    }
}
