package com.nekospeak.tts.engine

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.TextToSpeech
import android.util.Log

/**
 * Pipeline to stream generated audio samples safely to Android's SynthesisCallback.
 * Manages states, sequencing, float-to-PCM16 conversion, and peak normalization.
 *
 * CRITICAL: Must use ENCODING_PCM_16BIT, NOT ENCODING_PCM_FLOAT. The TTS framework's
 * BlockingAudioTrack.writeToAudioTrack() uses AudioTrack.write(byte[], ...) which
 * explicitly rejects ENCODING_PCM_FLOAT (returns ERROR_INVALID_OPERATION). Using
 * PCM_FLOAT would cause SILENT AUDIO in every ebook reader (MoonReader, ReadEra, etc.)
 * that calls TextToSpeech.speak(). Verified against AOSP source:
 *   BlockingAudioTrack.createStreamingAudioTrack() → AudioTrack with our format
 *   BlockingAudioTrack.writeToAudioTrack(byte[])  → AudioTrack.write(bytes, ...)
 *   AudioTrack.write(byte[], ...):
 *     if (mAudioFormat == AudioFormat.ENCODING_PCM_FLOAT) return ERROR_INVALID_OPERATION;
 */
class SynthesisCallbackPipeline(
    private val callback: SynthesisCallback,
    private val sampleRate: Int,
    private val enableNormalization: Boolean = true,
) : TtsAudioSink {
    companion object {
        private const val TAG = "SynthesisCallbackPipeline"
    }

    private var state = State.INIT

    @Volatile private var isCancelled = false
    private val stateMutex = Any()

    // Cumulative audio frame count for rangeStart word-boundary highlighting.
    // Each PCM16 mono sample = 1 frame. Updated as audio is sent to the framework.
    private var cumulativeFrames: Int = 0

    enum class State {
        INIT,
        STARTED,
        DONE,
        ERROR,
    }

    fun start() {
        synchronized(stateMutex) {
            if (state != State.INIT) {
                Log.w(TAG, "Cannot start pipeline, current state: $state")
                return
            }
            if (isCancelled) {
                state = State.ERROR
                callback.error()
                return
            }
            // MUST use PCM_16BIT: the TTS framework's BlockingAudioTrack uses
            // AudioTrack.write(byte[], ...) which rejects ENCODING_PCM_FLOAT.
            val status = callback.start(sampleRate, AudioFormat.ENCODING_PCM_16BIT, 1)
            if (status == TextToSpeech.ERROR) {
                Log.e(TAG, "Failed to start SynthesisCallback")
                state = State.ERROR
                callback.error()
            } else {
                state = State.STARTED
            }
        }
    }

    /**
     * Appends float samples. Converts to PCM-16 and streams them.
     * Applies normalization if enabled.
     * @return true if streaming succeeded and should continue, false if cancelled or error occurred
     */
    override fun onAudioAvailable(samples: FloatArray): Boolean {
        if (isCancelled) return false

        synchronized(stateMutex) {
            if (state != State.STARTED) {
                Log.w(TAG, "Audio available but pipeline state is: $state")
                return false
            }
        }

        if (samples.isEmpty()) return true

        val pcmData = Pcm16.encode(samples, normalize = enableNormalization)

        // 3. Write in chunks (framework's getMaxBufferSize() returns fixed 8192)
        val maxBufferSize = callback.maxBufferSize
        var offset = 0
        while (offset < pcmData.size) {
            if (isCancelled) return false
            val bytesToWrite = minOf(maxBufferSize, pcmData.size - offset)

            synchronized(stateMutex) {
                if (state != State.STARTED) return false
                val ret = callback.audioAvailable(pcmData, offset, bytesToWrite)
                if (ret == TextToSpeech.ERROR) {
                    Log.w(TAG, "audioAvailable returned ERROR, stopping pipeline")
                    isCancelled = true
                    state = State.ERROR
                    callback.error()
                    return false
                }
            }
            // Track cumulative frames for rangeStart highlighting.
            // PCM16 mono: 2 bytes per frame (1 frame = 1 sample).
            cumulativeFrames += bytesToWrite / 2
            offset += bytesToWrite
        }
        return true
    }

    fun done() {
        synchronized(stateMutex) {
            if (state == State.STARTED) {
                callback.done()
                state = State.DONE
            } else if (state == State.INIT) {
                // If we completed without sending any audio (blank text case)
                callback.start(sampleRate, AudioFormat.ENCODING_PCM_16BIT, 1)
                callback.done()
                state = State.DONE
            }
        }
    }

    fun error() {
        synchronized(stateMutex) {
            if (state == State.STARTED || state == State.INIT) {
                callback.error()
                state = State.ERROR
            }
        }
    }

    fun stop() {
        isCancelled = true
        synchronized(stateMutex) {
            if (state == State.STARTED || state == State.INIT) {
                callback.error()
                state = State.ERROR
            }
        }
    }

    override fun isCancelled(): Boolean = isCancelled

    override fun getSampleRate(): Int = sampleRate

    /**
     * Report a text range for ebook reader word/sentence highlighting.
     *
     * Called by engines after generating audio for a chunk of text. Reports the character
     * range in the original input text, mapped to the current audio frame position so the
     * framework can fire UtteranceProgressListener.onRangeStart when playback reaches it.
     */
    override fun reportRange(
        charStart: Int,
        charEnd: Int,
    ) {
        if (state != State.STARTED) return
        try {
            callback.rangeStart(cumulativeFrames, charStart, charEnd)
        } catch (e: Exception) {
            // rangeStart is a best-effort API; don't crash synthesis if it fails
            Log.w(TAG, "rangeStart failed", e)
        }
    }


}
