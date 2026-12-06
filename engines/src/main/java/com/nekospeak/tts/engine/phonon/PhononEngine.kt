package com.nekospeak.tts.engine.phonon

import android.content.Context
import com.nekospeak.tts.engine.*
import java.io.File

/**
 * Loads the verified, user-requested mirror download. No token or model weights ship in the APK.
 */
class PhononEngine(private val context: Context) : TtsEngine {
    private val directory = File(context.filesDir, "phonon40")
    private val lock = Any()
    @Volatile private var handle = 0L
    @Volatile private var stopped = false

    private external fun open(directory: String): Long

    private var loaded = emptyList<String>()

    private external fun speak(
        handle: Long,
        voice: String,
        text: ByteArray,
        sink: TtsAudioSink,
    ): Boolean

    private external fun close(handle: Long)

    override suspend fun initialize(): Boolean =
        synchronized(lock) {
            if(!com.nekospeak.tts.data.PhononTerms.allowed(context,"phonon_40m_en"))return@synchronized false
            if (handle == 0L && directory.isDirectory) {
                System.loadLibrary("phonon_jni")
                com.nekospeak.tts.data.NativeCloneVoices.linkPhonon(context)
                loaded = getVoices()
                handle = open(directory.path)
            }
            handle != 0L
        }

    override suspend fun synthesize(request: SynthesisRequest, sink: TtsAudioSink) {
        synchronized(lock) {
            val voice = request.voice ?: "phonon:en:default"
            require(voice in getVoices())
            if (voice !in loaded && handle != 0L) {
                close(handle)
                handle = 0
                com.nekospeak.tts.data.NativeCloneVoices.linkPhonon(context)
                loaded = getVoices()
                handle = open(directory.path)
            }
            check(handle != 0L)
            stopped = false
            if (request.isCancelled() || sink.isCancelled()) return
            val receiver =
                object : TtsAudioSink by sink {
                    override fun onAudioAvailable(samples: FloatArray) =
                        !stopped &&
                            !request.isCancelled() &&
                            !sink.isCancelled() &&
                            sink.onAudioAvailable(samples)
                }
            check(
                speak(
                    handle,
                    voice.substringAfterLast(':'),
                    request.text.toByteArray(Charsets.UTF_8),
                    receiver,
                ) || stopped || request.isCancelled() || sink.isCancelled(),
            )
        }
    }

    override fun isInitialized() = handle != 0L

    override fun getSampleRate() = 24000

    override fun getVoices() =
        listOf("phonon:en:default") +
            com.nekospeak.tts.data.NativeCloneVoices.ids(context, "phonon_40m_en")

    override fun stop() {
        stopped = true
    }

    override fun release() {
        stopped = true
        synchronized(lock) {
            if (handle != 0L) close(handle)
            handle = 0
        }
    }
}
