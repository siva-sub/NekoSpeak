package com.nekospeak.tts.ui.components

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Audio recorder for voice cloning. Records audio as 16-bit PCM WAV at 24kHz (matching Pocket-TTS
 * requirements).
 */
class AudioRecorder(
    private val context: Context,
    private val durationLimit: Long = MAX_DURATION_MS,
) {

    companion object {
        private const val TAG = "AudioRecorder"
        const val SAMPLE_RATE = 24000
        const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        const val MAX_DURATION_MS = 30_000L
        const val MIN_DURATION_MS = 3_000L
    }

    private var audioRecord: AudioRecord? = null
    private var recordingThread: Thread? = null
    private var released = false
    @Volatile private var isRecording = false
    @Volatile private var discardRequested = false

    // Android audio effects for better voice quality
    private var noiseSuppressor: NoiseSuppressor? = null
    private var automaticGainControl: AutomaticGainControl? = null
    private var acousticEchoCanceler: AcousticEchoCanceler? = null

    private val _recordingState = MutableStateFlow<RecordingState>(RecordingState.Idle)
    val recordingState: StateFlow<RecordingState> = _recordingState.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private var outputFile: File? = null
    private var rawDataFile: File? = null

    sealed class RecordingState {
        object Idle : RecordingState()

        object Recording : RecordingState()

        data class Recorded(val audioPath: String, val durationMs: Long) : RecordingState()

        object Processing : RecordingState()

        data class Error(val message: String) : RecordingState()
    }

    /**
     * Start recording audio.
     *
     * @return true if recording started successfully
     */
    suspend fun startRecording(): Boolean =
        withContext(Dispatchers.IO) {
            synchronized(this@AudioRecorder) {
                if (released) return@withContext false
                try {
                    if (recordingThread?.isAlive == true || isRecording) {
                        Log.w(TAG, "Already recording")
                        return@withContext false
                    }

                    val bufferSize =
                        AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
                    if (
                        bufferSize == AudioRecord.ERROR_BAD_VALUE || bufferSize == AudioRecord.ERROR
                    ) {
                        _recordingState.value =
                            RecordingState.Error("Audio configuration not supported")
                        return@withContext false
                    }

                    // Use VOICE_RECOGNITION for better platform voice processing
                    audioRecord =
                        AudioRecord(
                            MediaRecorder.AudioSource.VOICE_RECOGNITION,
                            SAMPLE_RATE,
                            CHANNEL_CONFIG,
                            AUDIO_FORMAT,
                            bufferSize * 2,
                        )

                    if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                        _recordingState.value =
                            RecordingState.Error("Failed to initialize audio recorder")
                        audioRecord?.release()
                        audioRecord = null
                        return@withContext false
                    }

                    // Attach Android audio effects for better voice cloning quality
                    val sessionId = audioRecord!!.audioSessionId

                    // Noise Suppressor - removes background noise
                    if (NoiseSuppressor.isAvailable()) {
                        try {
                            noiseSuppressor = NoiseSuppressor.create(sessionId)
                            Log.i(TAG, "NoiseSuppressor attached: ${noiseSuppressor?.enabled}")
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to create NoiseSuppressor", e)
                        }
                    } else {
                        Log.i(TAG, "NoiseSuppressor not available on this device")
                    }

                    // Automatic Gain Control - normalizes volume levels
                    if (AutomaticGainControl.isAvailable()) {
                        try {
                            automaticGainControl = AutomaticGainControl.create(sessionId)
                            Log.i(
                                TAG,
                                "AutomaticGainControl attached: ${automaticGainControl?.enabled}",
                            )
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to create AutomaticGainControl", e)
                        }
                    } else {
                        Log.i(TAG, "AutomaticGainControl not available on this device")
                    }

                    // Acoustic Echo Canceler - removes echo (useful if playing audio while
                    // recording)
                    if (AcousticEchoCanceler.isAvailable()) {
                        try {
                            acousticEchoCanceler = AcousticEchoCanceler.create(sessionId)
                            Log.i(
                                TAG,
                                "AcousticEchoCanceler attached: ${acousticEchoCanceler?.enabled}",
                            )
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to create AcousticEchoCanceler", e)
                        }
                    } else {
                        Log.i(TAG, "AcousticEchoCanceler not available on this device")
                    }

                    // Create output files
                    val recordingsDir = File(context.cacheDir, "voice_recordings")
                    recordingsDir.mkdirs()

                    val timestamp = System.currentTimeMillis()
                    rawDataFile = File(recordingsDir, "recording_${timestamp}.raw")
                    outputFile = File(recordingsDir, "recording_${timestamp}.wav")

                    discardRequested = false
                    isRecording = true
                    _recordingState.value = RecordingState.Recording
                    _durationMs.value = 0L

                    audioRecord?.startRecording()

                    // Start recording thread
                    recordingThread =
                        Thread {
                            val raw = rawDataFile!!
                            val wav = outputFile!!
                            val start = android.os.SystemClock.elapsedRealtime()
                            try {
                                val totalSamples =
                                    FileOutputStream(raw).use { out ->
                                        com.nekospeak.tts.engine.capturePcm16(
                                            out,
                                            bufferSize / 2,
                                            durationLimit,
                                            recording = { isRecording },
                                            elapsedMs = {
                                                android.os.SystemClock.elapsedRealtime() - start
                                            },
                                            read = { buf -> audioRecord!!.read(buf, 0, buf.size) },
                                            progress = { ms, peak ->
                                                _durationMs.value = ms
                                                _amplitude.value = peak
                                            },
                                            maxSamples =
                                                (SAMPLE_RATE * durationLimit / 1000).toInt(),
                                        )
                                    }
                                if (!discardRequested) convertRawToWav(raw, wav, totalSamples)
                                synchronized(this@AudioRecorder) {
                                    if (!discardRequested)
                                        _recordingState.value =
                                            RecordingState.Recorded(
                                                wav.absolutePath,
                                                totalSamples * 1000L / SAMPLE_RATE,
                                            )
                                }
                            } catch (e: Exception) {
                                synchronized(this@AudioRecorder) {
                                    if (!discardRequested)
                                        _recordingState.value =
                                            RecordingState.Error("Recording failed: ${e.message}")
                                }
                            } finally {
                                synchronized(this@AudioRecorder) {
                                    isRecording = false
                                    releaseCapture()
                                    raw.delete()
                                    if (discardRequested) wav.delete()
                                }
                            }
                        }
                            .also { it.start() }

                    true
                } catch (e: SecurityException) {
                    isRecording = false
                    releaseCapture()
                    Log.e(TAG, "Microphone permission denied", e)
                    _recordingState.value = RecordingState.Error("Microphone permission required")
                    false
                } catch (e: Exception) {
                    isRecording = false
                    releaseCapture()
                    Log.e(TAG, "Failed to start recording", e)
                    _recordingState.value =
                        RecordingState.Error("Failed to start recording: ${e.message}")
                    false
                }
            }
        }

    /** Stop recording. */
    @Synchronized
    fun stopRecording() {
        isRecording = false
    }

    private fun releaseCapture() {
        runCatching { audioRecord?.stop() }

        // Release audio effects
        try {
            noiseSuppressor?.release()
            noiseSuppressor = null
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing NoiseSuppressor", e)
        }

        try {
            automaticGainControl?.release()
            automaticGainControl = null
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing AutomaticGainControl", e)
        }

        try {
            acousticEchoCanceler?.release()
            acousticEchoCanceler = null
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing AcousticEchoCanceler", e)
        }

        audioRecord?.release()
        audioRecord = null
        recordingThread = null

        _amplitude.value = 0f
    }

    /** Cancel recording and discard audio. */
    @Synchronized
    fun cancelRecording() {
        discardRequested = true
        stopRecording()
        if (recordingThread == null) {
            outputFile?.delete()
            rawDataFile?.delete()
        }
        _recordingState.value = RecordingState.Idle
    }

    /** Reset state to idle. */
    fun reset() {
        cancelRecording()
        _durationMs.value = 0L
        _amplitude.value = 0f
    }

    private fun convertRawToWav(rawFile: File, wavFile: File, totalSamples: Int) {
        val channels = 1
        val bitsPerSample = 16
        val byteRate = SAMPLE_RATE * channels * bitsPerSample / 8
        val dataSize = totalSamples * channels * bitsPerSample / 8

        val rawData = rawFile.readBytes()

        FileOutputStream(wavFile).use { fos ->
            // RIFF header
            fos.write("RIFF".toByteArray())
            fos.write(intToBytes(36 + dataSize)) // File size - 8
            fos.write("WAVE".toByteArray())

            // fmt subchunk
            fos.write("fmt ".toByteArray())
            fos.write(intToBytes(16)) // Subchunk size
            fos.write(shortToBytes(1)) // Audio format (PCM)
            fos.write(shortToBytes(channels.toShort()))
            fos.write(intToBytes(SAMPLE_RATE))
            fos.write(intToBytes(byteRate))
            fos.write(shortToBytes((channels * bitsPerSample / 8).toShort())) // Block align
            fos.write(shortToBytes(bitsPerSample.toShort()))

            // data subchunk
            fos.write("data".toByteArray())
            fos.write(intToBytes(dataSize))
            fos.write(rawData)
        }

        Log.d(TAG, "Converted to WAV: ${wavFile.absolutePath} (${wavFile.length()} bytes)")
    }

    private fun intToBytes(value: Int): ByteArray {
        return byteArrayOf(
            (value and 0xFF).toByte(),
            (value shr 8 and 0xFF).toByte(),
            (value shr 16 and 0xFF).toByte(),
            (value shr 24 and 0xFF).toByte(),
        )
    }

    private fun shortToBytes(value: Short): ByteArray {
        return byteArrayOf(
            (value.toInt() and 0xFF).toByte(),
            (value.toInt() shr 8 and 0xFF).toByte(),
        )
    }

    @Synchronized
    fun release() {
        released = true
        cancelRecording()
    }
}
