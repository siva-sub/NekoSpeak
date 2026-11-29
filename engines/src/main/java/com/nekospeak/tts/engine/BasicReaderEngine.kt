package com.nekospeak.tts.engine

import android.content.Context
import com.nekospeak.tts.utils.AssetUtils
import java.io.File

/**
 * Existing packaged eSpeak voices provide offline PCM when no matching neural bank is installed.
 */
class BasicReaderEngine(private val context: Context, private val lang: String) : TtsEngine {
    private val espeak = EspeakWrapper()
    private var rate = 0
    @Volatile private var stopped = false

    override suspend fun initialize(): Boolean {
        if (!File(context.filesDir, "espeak-ng-data/phontab").isFile)
            AssetUtils.extractAssets(context, "espeak-ng-data", context.filesDir)
        rate = espeak.initializeSafe(context.filesDir.absolutePath)
        return rate > 0
    }

    override fun getSampleRate() = rate

    override fun getVoices() = listOf("basic:$lang")

    override fun stop() {
        stopped = true
    }

    override fun release() {
        stop()
        rate = 0
    }

    override fun isInitialized() = rate > 0

    override suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink) {
        stopped = false
        var start = 0
        val text = request.text
        while (start < text.length && !stopped && !sink.isCancelled() && !request.isCancelled()) {
            var end = (start + 160).coerceAtMost(text.length)
            if (end < text.length) {
                val space = text.lastIndexOf(' ', end)
                if (space > start + 40) end = space
                if (text[end].isLowSurrogate()) end--
            }
            val chunk = text.substring(start, end).trim()
            start = end
            if (chunk.isEmpty()) continue
            val tag = if (lang == "zh") "cmn" else lang
            val pcm =
                checkNotNull(espeak.readAloud(chunk, tag, (175 * request.speed).toInt())) {
                    "No basic voice or audio for $lang"
                }
            var pos = 0
            while (pos < pcm.size) {
                if (stopped || sink.isCancelled() || request.isCancelled()) return
                val count = minOf(4096, pcm.size - pos)
                if (!sink.onAudioAvailable(FloatArray(count) { pcm[pos + it] / 32768f })) return
                pos += count
            }
        }
    }
}
