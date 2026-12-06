package com.nekospeak.tts.engine

import java.util.Locale

data class SynthesisRequest(
    val text: String,
    val voice: String? = null,
    val speed: Float = 1.0f,
    val language: String = "en-us",
    val locale: Locale? = null,
    val isCancelled: () -> Boolean = { false }
)

interface TtsAudioSink {
    fun onAudioAvailable(samples: FloatArray): Boolean
    fun isCancelled(): Boolean
    fun getSampleRate(): Int

    /**
     * Report a text range that is about to be spoken at the current audio position.
     * Used by ebook readers for word/sentence highlighting during TTS playback.
     *
     * @param charStart Start character index in the original input text
     * @param charEnd End character index (exclusive) in the original input text
     */
    fun reportRange(charStart: Int, charEnd: Int) { /* default no-op for backward compat */ }
}

interface TtsEngine {
    suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink)

    @Deprecated("Use synthesize(request, sink)", level = DeprecationLevel.WARNING)
    suspend fun generate(
        text: String,
        speed: Float = 1.0f,
        voice: String? = null,
        callback: (FloatArray) -> Boolean
    ) {
        val request = SynthesisRequest(text = text, voice = voice, speed = speed)
        val adapter = object : TtsAudioSink {
            override fun onAudioAvailable(samples: FloatArray): Boolean = callback(samples)
            override fun isCancelled(): Boolean = false
            override fun getSampleRate(): Int = this@TtsEngine.getSampleRate()
        }
        synthesize(request, adapter)
    }

    suspend fun initialize(): Boolean

    fun getSampleRate(): Int

    fun getVoices(): List<String>

    fun release()

    fun stop() {}

    fun isInitialized(): Boolean

    fun supportsVoiceCloning(): Boolean = false

    suspend fun cloneVoice(audioPath: String, voiceName: String): String? = null

    fun getClonedVoices(): List<String> = emptyList()

    fun deleteClonedVoice(voiceId: String): Boolean = false
}
