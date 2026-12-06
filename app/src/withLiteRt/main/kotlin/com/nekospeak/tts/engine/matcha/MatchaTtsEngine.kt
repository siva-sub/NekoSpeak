/*
 * Matcha pipeline adapted from Google AI Edge MatchaSynthesizer (Apache-2.0),
 * litert-samples@bf92263bf81487ddeaf2d3ef5cc6d6caa9973f14.
 * NekoSpeak adaptation: CPU baseline, explicit ownership, cancellation and
 * no-truncation chunking. See docs/adr/ADR-006-additive-model-backends.md.
 */
package com.nekospeak.tts.engine.matcha

import android.util.Log
import com.nekospeak.tts.engine.SynthesisRequest
import com.nekospeak.tts.engine.TtsAudioSink
import com.nekospeak.tts.engine.TtsEngine
import com.nekospeak.tts.engine.litert.LiteRtFloatGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque
import java.util.Random

/** Experimental until device release gates pass; model directory is caller-owned. */
internal class MatchaTtsEngine(
    private val directory: File,
    private val seed: Long? = null,
) : TtsEngine {
    private val lock = Any()
    private var resources: Resources? = null

    @Volatile private var stopped = false

    override suspend fun initialize(): Boolean =
        withContext(Dispatchers.Default) {
            val context = currentCoroutineContext()
            synchronized(lock) {
                context.ensureActive()
                if (resources != null) return@synchronized true
                try {
                    resources = Resources.open(directory) { context.ensureActive() }
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Log.e("MatchaTtsEngine", "Initialization failed", failure)
                    false
                } catch (failure: LinkageError) {
                    Log.e("MatchaTtsEngine", "LiteRT unavailable on this ABI", failure)
                    false
                }
            }
        }

    override suspend fun synthesize(
        request: SynthesisRequest,
        sink: TtsAudioSink,
    ) = withContext(Dispatchers.Default) {
        require(
            request.language
                .substringBefore('-')
                .substringBefore('_')
                .lowercase() == "en",
        ) { "Matcha supports English only" }
        require(request.voice == null || request.voice == VOICE) { "Unknown Matcha voice: ${request.voice}" }
        require(sink.getSampleRate() == SAMPLE_RATE) { "Matcha requires a 22050 Hz sink" }
        require(request.speed.isFinite() && request.speed in 0.25f..4f) { "Matcha speed must be 0.25..4" }
        val context = currentCoroutineContext()
        synchronized(lock) {
            val state = checkNotNull(resources) { "Matcha is not initialized" }
            stopped = false

            fun checkCancelled() {
                context.ensureActive()
                if (stopped || request.isCancelled() || sink.isCancelled()) throw CancellationException("Matcha synthesis stopped")
            }
            checkCancelled()
            if (request.text.isBlank()) return@synchronized
            val ids = state.frontend.phonemize(request.text, ::checkCancelled)
            require(ids.isNotEmpty()) { "Text produced no Matcha phonemes" }
            val pending = ArrayDeque<IntArray>()
            pending.add(ids)
            val random = seed?.let { Random(it) } ?: Random()
            while (pending.isNotEmpty()) {
                checkCancelled()
                val chunk = pending.removeFirst()
                val audio =
                    if (chunk.size >
                        MatchaMath.MAX_PHONEMES
                    ) {
                        null
                    } else {
                        state.synthesize(chunk, request.speed, random, ::checkCancelled)
                    }
                if (audio == null) {
                    val (first, second) = MatchaMath.split(chunk, state.frontend.spaceId)
                    pending.addFirst(second)
                    pending.addFirst(first)
                    continue
                }
                checkCancelled()
                if (!sink.onAudioAvailable(audio)) throw CancellationException("Matcha audio sink stopped")
            }
        }
    }

    override fun stop() {
        stopped = true
    }

    override fun release() {
        stop()
        synchronized(lock) {
            val previous = resources
            resources = null
            previous?.close()
        }
    }

    override fun isInitialized(): Boolean = synchronized(lock) { resources != null }

    override fun getSampleRate(): Int = SAMPLE_RATE

    override fun getVoices(): List<String> = listOf(VOICE)

    private class Resources(
        val frontend: MatchaFrontend,
        val embedding: FloatArray,
        val graphs: List<LiteRtFloatGraph>,
    ) : Closeable {
        fun synthesize(
            ids: IntArray,
            speed: Float,
            random: Random,
            checkCancelled: () -> Unit,
        ): FloatArray? {
            val text = MatchaMath.embed(ids, embedding)
            checkCancelled()
            val encoded = graphs[1].run(text.embedding, text.mask)
            check(encoded.size == 2)
            val melInput = MatchaMath.regulate(encoded[0], encoded[1], text.mask, speed) ?: return null
            checkCancelled()
            val x = FloatArray(MatchaMath.FEATURES * MatchaMath.MEL)
            for (channel in 0 until MatchaMath.FEATURES) {
                for (frame in 0 until melInput.length) x[channel * MatchaMath.MEL + frame] = random.nextGaussian().toFloat()
            }
            val steps = 10
            var time = 0f
            val dt = 1f / steps
            repeat(steps) {
                checkCancelled()
                val velocity = graphs[2].run(x, melInput.mean, MatchaMath.timeEmbedding(time), melInput.mask).single()
                check(velocity.size == x.size && velocity.all { value -> value.isFinite() }) { "Invalid Matcha decoder output" }
                for (i in x.indices) x[i] += dt * velocity[i]
                time += dt
            }
            val mel = FloatArray(x.size)
            for (channel in 0 until MatchaMath.FEATURES) {
                for (frame in 0 until melInput.length) {
                    val i = channel * MatchaMath.MEL + frame
                    mel[i] = x[i] * 2.116101f - 5.536622f
                }
            }
            checkCancelled()
            val waveform = graphs[3].run(mel).single()
            check(waveform.size == MatchaMath.MEL * MatchaMath.HOP && waveform.all { it.isFinite() }) { "Invalid Matcha vocoder output" }
            return FloatArray(melInput.length * MatchaMath.HOP) { waveform[it].coerceIn(-1f, 1f) }
        }

        override fun close() {
            graphs.asReversed().forEach { it.close() }
        }

        companion object {
            fun open(
                dir: File,
                checkCancelled: () -> Unit,
            ): Resources {
                val opened = mutableListOf<LiteRtFloatGraph>()
                try {
                    for (name in listOf(
                        "dp_g2p_matcha_fp16.tflite",
                        "matcha_textenc_fp16.tflite",
                        "matcha_decoder_fp16.tflite",
                        "matcha_vocoder_fp16.tflite",
                    )) {
                        checkCancelled()
                        opened.add(LiteRtFloatGraph.open(File(dir, name)))
                    }
                    val bytes = File(dir, "emb.bin").readBytes()
                    require(bytes.size == 178 * MatchaMath.CHANNELS * 4) { "Invalid Matcha embedding table" }
                    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                    val embedding = FloatArray(bytes.size / 4) { buffer.float }
                    require(embedding.all { it.isFinite() })
                    val frontend = MatchaFrontend(dir, opened[0])
                    checkCancelled()
                    return Resources(frontend, embedding, opened)
                } catch (failure: Throwable) {
                    opened.asReversed().forEach { graph ->
                        try {
                            graph.close()
                        } catch (closeFailure: Throwable) {
                            failure.addSuppressed(closeFailure)
                        }
                    }
                    throw failure
                }
            }
        }
    }

    companion object {
        const val SAMPLE_RATE = 22050
        const val VOICE = "matcha_ljspeech"
    }
}
