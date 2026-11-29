package com.nekospeak.tts.service

import com.nekospeak.tts.engine.TtsEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Owns the service engine; one-shot request engines are never installed here. */
internal class ServiceEngines(
    private val scope: CoroutineScope,
    private val onFailure: (Throwable) -> Unit,
) {
    private val synthesis = Mutex()
    private var generation = 0L
    private var closed = false
    @Volatile private var loading: Job? = null

    private data class Loaded(val model: String, val engine: TtsEngine)

    @Volatile private var loaded: Loaded? = null
    private var alternate: Loaded? =
        null // synthesis mutex owns the single warm read-aloud fallback
    val current: TtsEngine?
        get() = loaded?.engine

    fun forModel(model: String): TtsEngine? = loaded?.takeIf { it.model == model }?.engine

    @Synchronized
    fun reload(model: String = "", create: () -> TtsEngine) {
        if (closed) return
        val ticket = ++generation
        loading?.cancel()
        loading =
            scope.launch(Dispatchers.IO) {
                var unpublished: TtsEngine? = null
                try {
                    val candidate = create()
                    unpublished = candidate
                    if (!candidate.initialize()) return@launch
                    synthesis.withLock {
                        val previous =
                            synchronized(this@ServiceEngines) {
                                if (closed || generation != ticket) return@withLock
                                val old = current
                                alternate?.engine?.let {
                                    runCatching(it::release).onFailure(onFailure)
                                }
                                alternate = null
                                loaded = Loaded(model, candidate)
                                unpublished = null
                                old
                            }
                        if (previous !== candidate) previous?.release()
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (failure: Throwable) {
                    onFailure(failure)
                } finally {
                    // Initialization may fail or finish after a newer model was selected.
                    unpublished?.let { runCatching(it::release).onFailure(onFailure) }
                }
            }
    }

    suspend fun awaitLoading(timeoutMs: Long) {
        val job = loading ?: return
        withTimeoutOrNull(timeoutMs) { job.join() }
    }

    /** Take the snapshot under the same lock that protects replacement and release. */
    suspend fun <T> use(model: String = "", block: suspend (TtsEngine?) -> T): T =
        synthesis.withLock {
            block(forModel(model))
        }

    /**
     * The synthesis lease covers init, use, replacement and release; never mutate saved selection.
     */
    suspend fun <T> useRouted(
        model: String,
        create: () -> TtsEngine,
        block: suspend (TtsEngine?) -> T,
    ): T = synthesis.withLock {
        if (closed) return@withLock block(null)
        val primary = forModel(model)
        if (primary != null) return@withLock block(primary)
        if (alternate?.model != model) {
            alternate?.engine?.let { runCatching(it::release).onFailure(onFailure) }
            alternate = null
            val candidate = create()
            try {
                if (candidate.initialize()) alternate = Loaded(model, candidate)
            } finally {
                if (alternate?.engine !== candidate) candidate.release()
            }
        }
        block(alternate?.engine)
    }

    suspend fun dropAlternate() = synthesis.withLock {
        alternate?.engine?.let { runCatching(it::release).onFailure(onFailure) }
        alternate = null
    }

    suspend fun close() {
        synchronized(this) {
            closed = true
            loading?.cancel()
        }
        synthesis.withLock {
            val previous = current
            loaded = null
            alternate?.engine?.let { runCatching(it::release).onFailure(onFailure) }
            alternate = null
            previous?.release()
        }
    }
}
