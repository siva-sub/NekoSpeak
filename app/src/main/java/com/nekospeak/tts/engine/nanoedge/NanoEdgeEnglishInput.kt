package com.nekospeak.tts.engine.nanoedge

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.GZIPInputStream
import org.json.JSONObject

/** Restricted diagnostic grammar: determiner, colour, noun, 'is', participle, period.
 * Never substitutes a stored sentence vector or guesses unfamiliar pronunciations. */
internal class NanoEdgeEnglishInput(private val dir: File) {
    private val config = JSONObject(File(dir,"config.json").readText())
    private val vocab = config.getJSONObject("vocab")
    private val pos = config.getJSONObject("tags")
    private val voices = File(dir,"voices.safetensors")
    init {
        require(voices.isFile && listOf("us","gb").all { File(dir,"frontend/lexicon-$it.tsv.gz").isFile }) { "Missing nano-edge voice or pronunciation dictionary" }
    }
    fun prepare(text: String, voice: String): Triple<LongArray,LongArray,FloatArray> {
        val region = when (voice) { "af_heart" -> "us"; "bf_emma" -> "gb"; else -> error("Unsupported voice") }
        val pattern = Regex("(the)\\s+(red|blue|green|black|white)\\s+([a-z]+)\\s+(is)\\s+([a-z]+ing)\\s*\\.")
        val words = requireNotNull(pattern.matchEntire(text.trim().lowercase(Locale.ROOT))) { "Unsupported English sentence structure" }.groupValues.drop(1)
        val phones = mutableMapOf<String,String>()
        val wanted = words.toSet()
        GZIPInputStream(File(dir,"frontend/lexicon-$region.tsv.gz").inputStream()).bufferedReader().useLines { lines ->
            for (line in lines) {
                val fields = line.split('\t',limit=3)
                if (fields.size==3 && fields[0]=="g" && fields[1] in wanted) phones[fields[1]]=fields[2]
                if (phones.size==wanted.size) break
            }
        }
        val ids=mutableListOf(0L); val tags=mutableListOf(0L)
        fun emit(chars:String,tag:String) { for (ch in chars) { ids += vocab.getLong(ch.toString()); tags += pos.getLong(tag) } }
        val roles=listOf("DT","JJ","NN","VBZ","VBG")
        for ((i,word) in words.withIndex()) {
            if(i>0) emit(" ","<sp>")
            val phonemes=requireNotNull(phones[word]) { "No dictionary pronunciation for $word" }
            emit(if(i==0) "ðə" else phonemes,roles[i])
        }
        emit(".",".");ids+=0L;tags+=0L
        val style = RandomAccessFile(voices,"r").use { f ->
            val headerSize=java.lang.Long.reverseBytes(f.readLong());require(headerSize in 1..1048576)
            val bytes=ByteArray(headerSize.toInt());f.readFully(bytes)
            val meta=JSONObject(String(bytes,Charsets.UTF_8)).getJSONObject(voice)
            val shape=meta.getJSONArray("shape");require(meta.getString("dtype")=="F32" && shape.length()==2 && shape.getInt(1)==256)
            val offsets=meta.getJSONArray("data_offsets");val start=offsets.getLong(0);val end=offsets.getLong(1); val rows=shape.getInt(0)
            require(rows>0 && start>=0 && end-start==rows*1024L && end<=f.length()-8-headerSize)
            f.seek(8+headerSize+start+minOf(ids.size-3,rows-1)*1024L);val row=ByteArray(1024);f.readFully(row)
            FloatArray(256).also { ByteBuffer.wrap(row).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it) }
        }
        return Triple(ids.toLongArray(),tags.toLongArray(),style)
    }
}
