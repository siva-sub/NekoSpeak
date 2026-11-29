package com.nekospeak.tts

import android.content.ComponentCallbacks2
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeechService
import android.util.Log
import com.nekospeak.tts.service.ForegroundPlayback
import com.nekospeak.tts.service.FrameworkSynthesis
import com.nekospeak.tts.service.FrameworkVoices
import com.nekospeak.tts.engine.G2pCache
import com.nekospeak.tts.engine.TtsEngine
import com.nekospeak.tts.support.SupportLogStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/**
 * NekoSpeak Text-to-Speech Service
 *
 * Provides TTS functionality using ONNX-based engines:
 * - Kokoro: Fast, simple TTS with multiple voices
 * - Pocket-TTS: Streaming, voice cloning support
 * - Piper: Multiple voice models
 *
 * Thread-safety: Uses Mutex to serialize synthesis and engine reload.
 * This prevents "engine released while generating" races.
 *
 * Memory Management: Implements ComponentCallbacks2 to respond to Android
 * memory pressure callbacks by evicting G2P caches.
 */
class NekoTtsService :
    TextToSpeechService(),
    ComponentCallbacks2 {
    companion object {
        private const val TAG = "NekoTtsService"
        private const val QUERY_TIMEOUT_MS = 2000L
    }

    // G2P cache for phoneme results with memory pressure awareness
    private lateinit var g2pCache: G2pCache

    // Track current language for cache eviction decisions
    private val currentLanguage = AtomicReference("en-us")

    private val exceptionHandler =
        kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "CRITICAL: Uncaught Coroutine Exception", throwable)
        }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + exceptionHandler)

    private val engines = com.nekospeak.tts.service.ServiceEngines(serviceScope) { failure ->
        Log.e(TAG, "Engine initialization or release failed", failure)
        SupportLogStore.log(applicationContext, TAG, "Engine lifecycle failure", failure)
    }
    private val currentEngine: TtsEngine? get() = engines.forModel(prefsManager.currentModel)

    private val playback by lazy { ForegroundPlayback(this) }
    private val synthesis by lazy { FrameworkSynthesis(applicationContext, prefsManager, engines, playback, currentLanguage::set) }
    private val reader by lazy { FrameworkVoices(this, prefsManager, { currentEngine }, { resolveReadyEngine(QUERY_TIMEOUT_MS) }) }

    // Android calls onLoadLanguage from TextToSpeechService.onCreate(), before our onCreate resumes.
    private val prefsManager by lazy { com.nekospeak.tts.data.PrefsManager.forApp(this) }

    private val prefsListener =
        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                "current_model", "cpu_threads" -> {
                    Log.i(TAG, "Preference '$key' changed. Reloading engine...")
                    reloadEngine()
                }

                "current_voice" -> {
                    Log.i(TAG, "Voice changed. Will be applied on next synthesis.")
                }
            }
        }

    // Supported languages — expanded for multilingual support
    // Includes English variants plus languages supported by Piper voices
    // Fixes: https://github.com/siva-sub/NekoSpeak/issues/11 (system-wide TTS recognition)

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "NekoTtsService created")
        SupportLogStore.log(this, TAG, "Service created")

        // Initialize G2P cache with memory pressure awareness
        g2pCache = G2pCache(maxSizePerLanguage = 500)

        // Register for Android memory pressure callbacks
        registerComponentCallbacks(this)
        Log.d(TAG, "Registered ComponentCallbacks2")

        // Register Prefs Listener
        getSharedPreferences("nekospeak_prefs", MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(prefsListener)

        // Start engine initialization
        reloadEngine()
    }

    private fun reloadEngine() {
        val model = prefsManager.currentModel
        engines.reload(model) {
            SupportLogStore.log(applicationContext, TAG, "Initializing engine for model=$model")
            com.nekospeak.tts.engine.EngineFactory.createEngine(applicationContext, model)
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        // Unregister memory callbacks
        unregisterComponentCallbacks(this)

        // Clear G2P cache
        g2pCache.clear()

        getSharedPreferences("nekospeak_prefs", MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(prefsListener)

        playback.stop()

        runBlocking { engines.close() }; synthesis.close()
        serviceScope.cancel()
        Log.i(TAG, "NekoTtsService destroyed")
    }

    /**
     * Handle Android memory pressure callbacks.
     *
     * Evicts G2P caches based on system memory pressure level.
     */
    override fun onTrimMemory(level: Int) {
        Log.d(TAG, "onTrimMemory called with level: $level")
        when (level) {
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE,
            -> {
                // Light pressure: evict non-current language caches
                Log.i(TAG, "Memory pressure moderate - evicting non-current language caches")
                g2pCache.evictLanguagesExcept(currentLanguage.get())
            }

            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE,
            -> {
                // Critical pressure: clear all caches
                Log.w(TAG, "Memory pressure critical - clearing all G2P caches")
                g2pCache.clear()
                serviceScope.launch { engines.dropAlternate() }
            }
        }
    }

    override fun onLowMemory() {
        // Deprecated but still called on older Android versions
        Log.w(TAG, "onLowMemory called - delegating to onTrimMemory")
        onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        // No-op for TTS service - language changes are handled through synthesis requests
    }

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?) =
        reader.onIsLanguageAvailable(lang, country, variant)
    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?) =
        reader.onGetDefaultVoiceNameFor(lang, country, variant)
    override fun onIsValidVoiceName(voiceName: String?) = reader.onIsValidVoiceName(voiceName)
    override fun onLoadVoice(voiceName: String?) = reader.onLoadVoice(voiceName)
    override fun onGetLanguage() = reader.onGetLanguage()
    override fun onLoadLanguage(lang: String?, country: String?, variant: String?) = reader.onLoadLanguage(lang, country, variant)
    override fun onGetVoices() = reader.onGetVoices()

    override fun onStop() = synthesis.stop()
    override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) = synthesis.synthesize(request, callback)

    private fun resolveReadyEngine(timeoutMs: Long): TtsEngine? {
        currentEngine?.let { if (it.isInitialized()) return it }

        runBlocking { engines.awaitLoading(timeoutMs) }
        return currentEngine?.takeIf { it.isInitialized() }
    }
}
