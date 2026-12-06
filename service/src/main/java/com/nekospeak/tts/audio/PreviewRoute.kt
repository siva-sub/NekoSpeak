package com.nekospeak.tts.audio

/** One preview owns the device route. Ignore callbacks from flushed utterances and disposed clients. */
internal class PreviewRoute {
    private var serial = 0L
    private var owner: Any? = null
    private var id: String? = null
    private var clear: (() -> Unit)? = null

    @Synchronized fun begin(client: Any, apply: () -> (() -> Unit)): String {
        reset()
        clear = apply()
        owner = client
        return "preview_${++serial}".also { id = it }
    }

    @Synchronized fun finish(client: Any, utterance: String?): Boolean {
        if (owner !== client || utterance == null || id != utterance) return false
        reset()
        return true
    }

    @Synchronized fun dispose(client: Any) { if (owner === client) reset() }

    private fun reset() {
        val cleanup = clear
        owner = null
        id = null
        clear = null
        cleanup?.invoke()
    }
}
