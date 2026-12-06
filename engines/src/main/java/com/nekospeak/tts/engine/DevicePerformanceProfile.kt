package com.nekospeak.tts.engine

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared device performance profiler — adapts engine parameters to the device's actual speed.
 *
 * Inspired by Pocket-TTS's PerformanceTracker but generalized across all engines. Measures
 * the real-time factor (RTF = generation_time / audio_duration) from real synthesis calls,
 * classifies the device as FAST/MEDIUM/SLOW, and recommends engine-specific parameters.
 *
 * Re-evaluates every N samples to handle thermal throttling (CPU slows down as the device
 * heats up during long reading sessions).
 *
 * Usage:
 *   val profile = DevicePerformanceProfile.instance
 *   profile.recordRtf(generationMs, audioDurationMs)
 *   val steps = profile.recommendedSupertonicSteps  // 8/6/5 based on device class
 */
class DevicePerformanceProfile private constructor() {
    companion object {
        private const val TAG = "DevicePerfProfile"
        private const val MAX_SAMPLES = 20
        private const val RECALC_INTERVAL = 5

        @Volatile
        private var instance: DevicePerformanceProfile? = null

        fun getInstance(): DevicePerformanceProfile =
            instance ?: synchronized(this) {
                instance ?: DevicePerformanceProfile().also { instance = it }
            }
    }

    enum class DeviceClass {
        FAST, // RTF < 0.8: generates faster than real-time
        MEDIUM, // RTF 0.8-1.5: near real-time
        SLOW, // RTF > 1.5: slower than real-time (budget devices, thermal throttle)
    }

    private val samples = ArrayDeque<Pair<Float, Long>>() // (rtf, timestampMs)
    private var totalRecordings = 0

    private val _deviceClass = MutableStateFlow(DeviceClass.MEDIUM)
    val deviceClass = _deviceClass.asStateFlow()
    val currentClass: DeviceClass get() = _deviceClass.value

    // Engine-specific recommendations (derived from device class).
    // These are INITIAL values — engines should still adapt within a session if they have
    // their own fine-grained trackers (e.g., Kokoro's ChunkPerformanceTracker).

    /** Supertonic denoising steps: 8 (high quality) / 6 (balanced) / 5 (fast). */
    val recommendedSupertonicSteps: Int
        get() =
            when (currentClass) {
                DeviceClass.FAST -> 8
                DeviceClass.MEDIUM -> 7
                DeviceClass.SLOW -> 5
            }

    /**
     * Kokoro initial streaming token chunk size.
     * Smaller = faster first audio on slow devices; larger = better throughput on fast devices.
     */
    val recommendedKokoroInitialChunk: Int
        get() =
            when (currentClass) {
                DeviceClass.FAST -> 48
                DeviceClass.MEDIUM -> 32
                DeviceClass.SLOW -> 20
            }

    /** Piper SentenceBuffer maxChars: controls how much text per ONNX inference. */
    val recommendedPiperMaxChars: Int
        get() =
            when (currentClass) {
                DeviceClass.FAST -> 300
                DeviceClass.MEDIUM -> 200
                DeviceClass.SLOW -> 120
            }

    @Synchronized
    fun recordRtf(
        generationMs: Long,
        audioDurationMs: Long,
    ) {
        if (audioDurationMs <= 0 || generationMs <= 0) return

        val rtf = generationMs.toFloat() / audioDurationMs.toFloat()
        val now = System.currentTimeMillis()

        samples.addLast(rtf to now)
        if (samples.size > MAX_SAMPLES) samples.removeFirst()
        totalRecordings++

        if (totalRecordings >= 3 && totalRecordings % RECALC_INTERVAL == 0) {
            recalculate()
        }
    }

    /**
     * One-shot probe: if we have no data yet, classify based on CPU core count as a fallback.
     * Called at engine init so parameters are reasonable from the first synthesis.
     */
    fun probeIfCold() {
        if (samples.isNotEmpty()) return
        val cores = Runtime.getRuntime().availableProcessors()
        _deviceClass.value =
            when {
                cores >= 8 -> DeviceClass.FAST
                cores >= 4 -> DeviceClass.MEDIUM
                else -> DeviceClass.SLOW
            }
        Log.d(TAG, "Cold probe: cores=$cores → ${_deviceClass.value}")
    }

    private fun recalculate() {
        if (samples.isEmpty()) return
        val avgRtf = samples.map { it.first }.average().toFloat()
        val newClass =
            when {
                avgRtf < 0.8f -> DeviceClass.FAST
                avgRtf < 1.5f -> DeviceClass.MEDIUM
                else -> DeviceClass.SLOW
            }
        if (newClass != _deviceClass.value) {
            Log.i(TAG, "Device class changed: ${_deviceClass.value} → $newClass (avgRtf=${"%.2f".format(avgRtf)})")
            _deviceClass.value = newClass
        }
    }

    fun reset() {
        samples.clear()
        totalRecordings = 0
        _deviceClass.value = DeviceClass.MEDIUM
    }
}
