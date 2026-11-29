package com.nekospeak.tts.engine.phonon

import ai.onnxruntime.*
import android.content.Context
import android.net.Uri
import com.nekospeak.tts.data.*
import com.nekospeak.tts.engine.OnnxRuntimeManager
import com.nekospeak.tts.engine.OrtModelLoader
import java.io.*
import java.nio.*
import kotlin.math.sqrt

/** Blocking local-only enrollment. No client or network access here. */
object PhononEnrollment {
    const val MAX_SECONDS = 120

    fun encode(context: Context, wav: Uri, name: String, model: String, language: String): String {
        require(
            model in setOf(PhononImport.ID, PhononLibrary.MULTI) &&
                PhononTerms.allowed(context, model),
        ) {
            "Accept the Phonon terms first."
        }
        val lang = language.lowercase().substringBefore('-')
        require(
            if (model == PhononImport.ID) lang == "en"
            else lang in setOf("en", "de", "fr", "es", "pt"),
        )
        require(name.trim().length in 1..80)
        require(PhononEncoderPack.ready(context)) { "Download the voice encoder first." }
        val pcm =
            requireNotNull(context.contentResolver.openInputStream(wav)) {
                    "Cannot open the reference"
                }
                .use(::preparePcm)
        val env = OnnxRuntimeManager.getEnvironment()
        val values =
            try {
                OrtModelLoader.createSessionOptions(2).use { opts ->
                    OrtModelLoader.loadModel(env, PhononEncoderPack.file(context), opts).use {
                        session ->
                        val sum = FloatArray(512 * 125)
                        var used = 0
                        forEachSpeechWindow(pcm) { window, length ->
                            OnnxTensor.createTensor(
                                    env,
                                    FloatBuffer.wrap(window),
                                    longArrayOf(1, 1, 96000),
                                )
                                .use { input ->
                                    session.run(mapOf("pcm" to input)).use { r ->
                                        val t = r.get("speaker_wavs").get() as OnnxTensor
                                        check(
                                            t.info.shape.contentEquals(longArrayOf(1, 512, 125)) &&
                                                t.info.type == OnnxJavaType.FLOAT,
                                        )
                                        val floats = t.floatBuffer
                                        for (i in sum.indices) {
                                            val v = floats.get()
                                            check(v.isFinite())
                                            sum[i] += v * length
                                        }
                                    }
                                }
                            used += length
                        }
                        require(used > 0) { "Sample is silent or too quiet. Record clear speech." }
                        for (i in sum.indices) sum[i] /= used.toFloat()
                        sum
                    }
                }
            } finally {
                pcm.fill(0f)
            }
        val file = File.createTempFile("enroll-", ".safetensors", context.cacheDir)
        try {
            val json =
                """{"__metadata__":{"sig":"ba7a5a45","epoch":"300","model_ext":"ba7a5a45@300"},"speaker_wavs":{"dtype":"F32","shape":[1,512,125],"data_offsets":[0,256000]}}"""
            val header = json.padEnd((json.length + 7) / 8 * 8).toByteArray(Charsets.US_ASCII)
            val bb =
                ByteBuffer.allocate(8 + header.size + values.size * 4)
                    .order(ByteOrder.LITTLE_ENDIAN)
            bb.putLong(header.size.toLong())
            bb.put(header)
            bb.asFloatBuffer().put(values)
            file.writeBytes(bb.array())
            return if (model == PhononLibrary.MULTI)
                PhononLibrary.addCustom(context, file, name.trim(), lang)
            else NativeCloneVoices.add(context, model, Uri.fromFile(file), name.trim(), "")
        } finally {
            values.fill(0f)
            file.delete()
        }
    }

    /**
     * Bound the RIFF container before allocating. Mix channels, linearly resample to 24 kHz, retain
     * the whole recording for four-second encoder windows.
     */
    internal fun forEachSpeechWindow(pcm: FloatArray, consume: (FloatArray, Int) -> Unit) {
        for (start in pcm.indices step 96000) {
            val length = minOf(96000, pcm.size - start)
            val window = FloatArray(96000) { pcm[start + it % length] }
            val mean = window.average()
            if (window.sumOf { (it - mean) * (it - mean) } / window.size <= 0.0005 * 0.0005)
                continue
            consume(window, length)
        }
    }

    internal fun preparePcm(source: InputStream): FloatArray {
        val stream = DataInputStream(source)
        val prefix = ByteArray(12)
        stream.readFully(prefix)
        val header = ByteBuffer.wrap(prefix).order(ByteOrder.LITTLE_ENDIAN)
        require(
            String(prefix, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(prefix, 8, 4, Charsets.US_ASCII) == "WAVE",
        ) {
            "Choose a 16-bit PCM WAV file."
        }
        val size = header.getInt(4)
        require(size in 4..(MAX_SECONDS * 96000 * 2 * 2 + 65536)) { "WAV is too large or invalid." }
        val bytes = ByteArray(size - 4)
        stream.readFully(bytes)
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var rate = 0
        var channels = 0
        while (b.remaining() >= 8) {
            val tag = ByteArray(4)
            b.get(tag)
            val n = b.int
            require(n >= 0 && n <= b.remaining()) { "Truncated WAV chunk" }
            val start = b.position()
            when (tag.toString(Charsets.US_ASCII)) {
                "fmt " -> {
                    require(n >= 16 && b.short.toInt() == 1) {
                        "Use an uncompressed 16-bit PCM WAV."
                    }
                    channels = b.short.toInt()
                    rate = b.int
                    val byteRate = b.int
                    val block = b.short.toInt()
                    val depth = b.short.toInt()
                    require(
                        channels in 1..2 &&
                            rate in 8000..96000 &&
                            depth == 16 &&
                            block == channels * 2 &&
                            byteRate == block * rate,
                    ) {
                        "Use mono or stereo 16-bit PCM WAV at 8–96 kHz."
                    }
                }
                "data" -> {
                    require(rate > 0 && channels > 0 && n % (channels * 2) == 0)
                    val frames = n / (channels * 2)
                    require(frames in rate..(MAX_SECONDS * rate)) { "Choose up to two minutes of speech (at least one second)." }
                    val count = (frames.toLong() * 24000 + rate / 2) / rate
                    fun mono(i: Int): Float {
                        val p = start + i * channels * 2
                        return if (channels == 1) b.getShort(p) / 32768f
                        else (b.getShort(p).toInt() + b.getShort(p + 2)) / 65536f
                    }
                    val pcm =
                        FloatArray(count.toInt()) { i ->
                            val pos = i.toLong() * rate
                            val lo = (pos / 24000).toInt().coerceAtMost(frames - 1)
                            val a = mono(lo)
                            a + (mono(minOf(lo + 1, frames - 1)) - a) * (pos % 24000) / 24000f
                        }
                    val mean = pcm.average()
                    require(sqrt(pcm.sumOf { (it - mean) * (it - mean) } / pcm.size) > 0.0005) {
                        "Sample is silent or too quiet. Record clear speech."
                    }
                    return pcm
                }
            }
            require(n + (n and 1) <= bytes.size - start)
            b.position(start + n + (n and 1))
        }
        error("Missing WAV audio")
    }
}
