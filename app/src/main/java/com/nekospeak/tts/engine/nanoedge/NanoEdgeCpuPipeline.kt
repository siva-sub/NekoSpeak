package com.nekospeak.tts.engine.nanoedge

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.Random
import org.jtransforms.fft.DoubleFFT_1D

/** CPU reference path. The diagnostic jitter comes from the pinned host noise generator. */
internal class NanoEdgeCpuPipeline(private val dir: File, private val observe: ((String, OnnxTensor) -> Unit)? = null) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val sessions = mutableListOf<OrtSession>()
    init {
        try {
            OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(1)
                for (name in listOf("text_encoder", "text_frames", "decoder")) {
                    val file = File(dir, "onnx/$name.onnx")
                    require(file.isFile && File(file.path + ".data").isFile) { "Missing graph or external weights: $name" }
                    sessions += env.createSession(file.path, options)
                }
            }
        } catch (e: Throwable) { close(); throw e }
    }
    override fun close() { sessions.asReversed().forEach { it.close() }; sessions.clear() }

    fun run(ids: LongArray, tags: LongArray, style: FloatArray, speed: Float, diagnostic: Boolean?, checkCancelled: () -> Unit): FloatArray {
        val owned = mutableListOf<OnnxTensor>()
        fun floats(a: FloatArray, vararg shape: Long) = OnnxTensor.createTensor(env, FloatBuffer.wrap(a), shape).also(owned::add)
        fun longs(a: LongArray) = OnnxTensor.createTensor(env, LongBuffer.wrap(a), longArrayOf(1, a.size.toLong())).also(owned::add)
        try {
            checkCancelled()
            val s = floats(style, 1, style.size.toLong())
            sessions[0].run(mapOf("ids" to longs(ids), "tags" to longs(tags), "style" to s, "speed" to floats(floatArrayOf(speed), 1))).use { encoded ->
                observe?.invoke("style", s)
                observe?.invoke("hidden", encoded[0] as OnnxTensor)
                observe?.invoke("feat", encoded[1] as OnnxTensor)
                val dur = encoded[2] as OnnxTensor
                observe?.invoke("dur", dur)
                val values = dur.longBuffer
                var count = 0L
                while (values.hasRemaining()) count = Math.addExact(count, values.get())
                require(count in 1..8192) { "Unsupported frame count $count" }
                checkCancelled()
                sessions[1].run(mapOf("hidden" to encoded[0] as OnnxTensor, "feat" to encoded[1] as OnnxTensor, "dur" to dur, "style" to s, "frames" to floats(FloatArray(count.toInt()), count))).use { frames ->
                    observe?.invoke("asr", frames[0] as OnnxTensor)
                    observe?.invoke("energy", frames[2] as OnnxTensor)
                    val f0 = frames[1] as OnnxTensor
                    observe?.invoke("f0", f0)
                    val n = Math.toIntExact(Math.multiplyExact(f0.info.shape[1], 300L))
                    require(n in 1..4915200)
                    val noise = if (diagnostic == null) {
                        val rng = Random(0L)
                        FloatArray(n) { rng.nextGaussian().toFloat() }
                    } else FloatArray(n) { 0.125f }
                    checkCancelled()
                    val jitter = if (diagnostic == null) runtimeJitter(n) else FloatArray(n)
                    if (diagnostic == true) {
                        val file = File(dir, "jitter/$n.f32le")
                        require(file.isFile && file.length() == n * 4L) { "Missing diagnostic jitter for $n samples" }
                        ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(jitter)
                    }
                    checkCancelled()
                    sessions[2].run(mapOf("asr" to frames[0] as OnnxTensor, "f0" to f0, "energy" to frames[2] as OnnxTensor, "style" to s, "noise" to floats(noise, 1, n.toLong()), "jitter" to floats(jitter, 1, n.toLong()))).use { result ->
                        val waveform = result[0] as OnnxTensor
                        observe?.invoke("waveform", waveform)
                        val samples = waveform.floatBuffer
                        return FloatArray(samples.remaining()).also { samples.get(it) }
                    }
                }
            }
        } finally { owned.asReversed().forEach { it.close() } }
    }
    // Upstream uses independent Gaussian samples, retaining only bins <= 25 Hz.
    // Java's seeded RNG is reproducible but is not NumPy's bit stream.
    private fun runtimeJitter(n: Int): FloatArray {
        require(n % 2 == 0) // f0 frame count multiplied by 300
        val rng = Random(1L)
        val spectrum = DoubleArray(n) { rng.nextGaussian() }
        val fft = DoubleFFT_1D(n.toLong())
        fft.realForward(spectrum)
        spectrum[1] = 0.0 // packed Nyquist coefficient
        spectrum.fill(0.0, 2 * (25 * n / 24000 + 1), n)
        fft.realInverse(spectrum, true)
        return FloatArray(n) { spectrum[it].toFloat() }
    }
}
