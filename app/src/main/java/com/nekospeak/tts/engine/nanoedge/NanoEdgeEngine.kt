package com.nekospeak.tts.engine.nanoedge

import com.nekospeak.tts.engine.SynthesisRequest
import com.nekospeak.tts.engine.TtsAudioSink
import com.nekospeak.tts.engine.TtsEngine
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Isolated reference adapter; deliberately absent from the selectable model catalog. */
internal class NanoEdgeEngine(private val dir: File, private val diagnostic: Boolean? = null) : TtsEngine {
    private val lock = Any()
    private val generation = AtomicLong()
    private var frontend: NanoEdgeEnglishInput? = null
    private var graphs: NanoEdgeCpuPipeline? = null

    override suspend fun initialize(): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (graphs == null) {
                val loaded = NanoEdgeEnglishInput(dir)
                graphs = NanoEdgeCpuPipeline(dir)
                frontend = loaded
            }
            true
        }
    }

    override suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink) {
        val token = generation.get()
        withContext(Dispatchers.Default) {
            val ctx = currentCoroutineContext()
            fun checkCancellation() {
                ctx.ensureActive()
                if (generation.get() != token || request.isCancelled() || sink.isCancelled()) {
                    throw CancellationException("nano-edge synthesis stopped")
                }
            }
            synchronized(lock) {
                checkCancellation()
                val front = checkNotNull(frontend) { "nano-edge is not initialized" }
                val model = checkNotNull(graphs)
                require(request.language.substringBefore('-').substringBefore('_').equals("en", true)) { "English input required" }
                require(request.speed.isFinite() && request.speed > 0f) { "Invalid speed" }
                require(sink.getSampleRate() == getSampleRate()) { "24000 Hz sink required" }
                val voice = request.voice ?: "af_heart"
                require(voice in getVoices()) { "Unsupported nano-edge voice: $voice" }
                require(request.text.isNotBlank()) { "Empty nano-edge input" }
                val (ids, tags, style) = front.prepare(request.text, voice)
                checkCancellation()
                val wave = model.run(ids, tags, style, request.speed, diagnostic, ::checkCancellation)
                checkCancellation()
                check(wave.isNotEmpty() && wave.all { it.isFinite() } && wave.any { it != 0f }) { "Invalid nano-edge decoder waveform" }
                if (!sink.onAudioAvailable(wave)) throw CancellationException("nano-edge sink stopped")
            }
        }
    }

    override fun getSampleRate() = 24000
    override fun getVoices() = listOf("af_heart", "bf_emma")
    override fun isInitialized() = synchronized(lock) { graphs != null }
    override fun stop() { generation.incrementAndGet() }
    override fun release() {
        stop()
        synchronized(lock) {
            val model = graphs
            graphs = null
            frontend = null
            model?.close()
        }
    }
}
