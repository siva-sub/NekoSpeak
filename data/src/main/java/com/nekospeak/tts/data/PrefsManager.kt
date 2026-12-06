package com.nekospeak.tts.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class PrefsManager(
    context: Context,
) : EngineSettings {
    private val appContext = context
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        @Volatile private var appInstance: PrefsManager? = null
        /** UI and long-lived app services share one listener for the process. */
        fun forApp(context: Context): PrefsManager = appInstance ?: synchronized(this) {
            appInstance ?: PrefsManager(context.applicationContext).also { manager ->
                // 1.5.7 downloaded this optional encoder separately from speakers and TTS models.
                val dir = java.io.File(context.filesDir, "phonon_enrollment")
                java.io.File(dir, "phonon-reference-encoder-v1.onnx").delete()
                if (context.packageName == "com.nekospeak.tts.handsetqa") {
                    java.io.File(dir, "independent-trial-v1.onnx").delete()
                }
                appInstance = manager
            }
        }

        // Prefer the verified small graph on ARM64. Keep the existing Piper baseline on 32-bit devices.
        val offlineStarter: String get() = if (DistributionModels.offlineOnly || (android.os.Process.is64Bit() && android.os.Build.SUPPORTED_ABIS.contains("arm64-v8a")))
            SpeechModelIdentity.PARADEE_ENGLISH_ID else EngineSelection.BUNDLED_PIPER

        private const val PREFS_NAME = "nekospeak_prefs"
        private const val KEY_VOICE = "current_voice"
        private const val KEY_MODEL = "current_model"
        private const val LAST_PIPER = "last_piper_model"
        private fun voiceKey(model: String) = "selected_voice_for:$model"
        private const val KEY_THREADS = "cpu_threads"
        private const val KEY_SPEED = "speech_speed"
        private const val KEY_TOKEN_SIZE = "stream_token_size"
        private const val KEY_ONBOARDING_COMPLETE = "onboarding_complete"
        private const val KEY_THEME_COLOR = "app_theme_v2"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_POCKET_TEMP = "pocket_temperature"
        private const val KEY_POCKET_LSD = "pocket_lsd_steps"
        private const val KEY_POCKET_EOS = "pocket_frames_after_eos"
        private const val KEY_POCKET_DECODE = "pocket_decoding_mode"
        private const val KEY_POCKET_CHUNK = "pocket_decode_chunk_size"
        private const val KEY_AUDIO_STREAM = "audio_stream"
        private const val KEY_PREFER_SPEAKER_FOR_CALL_STREAM = "prefer_speaker_for_call_stream"
        private const val KEY_KOKORO_MODE = "kokoro_generation_mode"
        private const val KEY_SUPERTONIC_STEPS = "supertonic_steps"
        private const val KEY_VIETNAMESE_DIALECT = "vietnamese_dialect"

        // Older Settings screens incorrectly let users select these helpers as engines.
        internal fun speechEngineId(id: String?): String =
            if (DistributionModels.offlineOnly) SpeechModelIdentity.PARADEE_ENGLISH_ID else when (id) {
                null, "moss_nano" -> EngineSelection.BUNDLED_PIPER
                "kitten_nano" -> "kitten2_nano_en"
                "libtashkeel", "misaki_bart", "misaki", "espeak", "espeak-ng" -> "kokoro_v1.0"
                else -> id
            }
    }

    init {
        // Retiring an engine must not delete recordings or change any other saved selection.
        if (!DistributionModels.offlineOnly && prefs.getString(KEY_MODEL, null) == "kitten_nano") {
            prefs.edit().putString(KEY_MODEL, "kitten2_nano_en").putString(KEY_VOICE, SpeechModelDefaults.voice("kitten2_nano_en")).apply()
        }
        if (!DistributionModels.offlineOnly && prefs.getString(KEY_MODEL, null) == "moss_nano") {
            prefs.edit().putString(KEY_MODEL, EngineSelection.BUNDLED_PIPER)
                .putString(KEY_VOICE, EngineSelection.BUNDLED_VOICE).apply()
        }
    }

    // Reactive counter for theme updates
    private val _themeCounter = MutableStateFlow(0)
    val themeCounter by lazy {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        _themeCounter.asStateFlow()
    }

    private val listener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_THEME_COLOR || key == KEY_DARK_MODE) {
                _themeCounter.value += 1
            }
        }

    override var currentVoice: String
        get() = prefs.getString(KEY_VOICE, null)?.takeIf {
            !DistributionModels.offlineOnly || SpeechModelDefaults.acceptsVoice(currentModel, it)
        } ?: SpeechModelDefaults.voice(currentModel)
        set(value) { selectModel(currentModel, value) }

    override var currentModel: String
        get() = prefs.getString(KEY_MODEL, null)?.let(::speechEngineId) ?: offlineStarter
        set(value) { selectModel(value) }

    /** One edit updates the pair. Remember the outgoing legacy selection on the first switch. */
    fun selectModel(id: String, explicitVoice: String? = null): String = synchronized(PrefsManager::class.java) {
        val model = speechEngineId(id); val previous = currentModel
        val old = prefs.getString(KEY_VOICE, null)
        val candidate = explicitVoice ?: (if (model == previous) old else prefs.getString(voiceKey(model), null))
        val voice = candidate?.takeIf { usableVoice(model, it) } ?: SpeechModelDefaults.voice(model)
        val edit = prefs.edit()
        if (old != null && previous != model && usableVoice(previous, old)) edit.putString(voiceKey(previous), old)
        if (model.startsWith("piper_")) edit.putString(LAST_PIPER,model)
        edit.putString(KEY_MODEL, model).putString(KEY_VOICE, voice).putString(voiceKey(model), voice).apply()
        voice
    }

    internal fun forgetDeletedVoices(model: String, ids: Set<String>) = synchronized(PrefsManager::class.java) {
        val edit = prefs.edit()
        if (prefs.getString(voiceKey(model), null) in ids) edit.remove(voiceKey(model))
        if (currentModel == model && currentVoice in ids) edit.putString(KEY_VOICE, SpeechModelDefaults.voice(model))
        edit.apply()
    }

    fun lastPiperModel(): String = prefs.getString(LAST_PIPER,null)?.takeIf {
        it.startsWith("piper_") && (it == EngineSelection.BUNDLED_PIPER || VoiceRepository(appContext).getDownloadState(it.removePrefix("piper_")) == DownloadState.Downloaded)
    } ?: EngineSelection.BUNDLED_PIPER

    private fun usableVoice(model: String, voice: String): Boolean {
        if (!SpeechModelDefaults.acceptsVoice(model,voice)) return false
        if (model != "pocket_v1") return true
        return when {
            voice.startsWith("cloned_") -> PocketCloneFiles.exists(appContext.filesDir,voice)
            VoiceDefinitions.requiresDownload(voice) -> PocketVoiceRepository.isDownloaded(appContext,voice)
            else -> VoiceDefinitions.pocketPresets(appContext).any { it.id == voice }
        }
    }

    override var cpuThreads: Int
        get() = prefs.getInt(KEY_THREADS, 6).coerceIn(1,8)
        set(value) = prefs.edit().putInt(KEY_THREADS, value.coerceIn(1,8)).apply()

    var speechSpeed: Float
        get() = prefs.getFloat(KEY_SPEED, 1.0f)
        set(value) = prefs.edit().putFloat(KEY_SPEED, value).apply()

    override var streamTokenSize: Int
        get() = prefs.getInt(KEY_TOKEN_SIZE, 0)
        set(value) = prefs.edit().putInt(KEY_TOKEN_SIZE, value).apply()

    fun completeOnboarding(modelId: String, voiceId: String) {
        selectModel(modelId,voiceId)
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETE, true).apply()
    }

    var isOnboardingComplete: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_COMPLETE, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETE, value).apply()

    var appTheme: String
        get() = prefs.getString(KEY_THEME_COLOR, "BLUE") ?: "BLUE"
        set(value) = prefs.edit().putString(KEY_THEME_COLOR, value).apply()

    var darkMode: String
        get() = prefs.getString(KEY_DARK_MODE, "FOLLOW_SYSTEM") ?: "FOLLOW_SYSTEM"
        set(value) = prefs.edit().putString(KEY_DARK_MODE, value).apply()

    // Restored Pocket-TTS settings
    override var pocketTemperature: Float
        get() = prefs.getFloat(KEY_POCKET_TEMP, 0.7f)
        set(value) = prefs.edit().putFloat(KEY_POCKET_TEMP, value).apply()

    override var pocketLsdSteps: Int
        get() = prefs.getInt(KEY_POCKET_LSD, 10)
        set(value) = prefs.edit().putInt(KEY_POCKET_LSD, value).apply()

    override var pocketFramesAfterEos: Int
        get() = prefs.getInt(KEY_POCKET_EOS, 3)
        set(value) = prefs.edit().putInt(KEY_POCKET_EOS, value).apply()

    override var pocketDecodingMode: String
        get() = prefs.getString(KEY_POCKET_DECODE, "batch") ?: "batch"
        set(value) = prefs.edit().putString(KEY_POCKET_DECODE, value).apply()

    override var pocketDecodeChunkSize: Int
        get() = prefs.getInt(KEY_POCKET_CHUNK, 15)
        set(value) = prefs.edit().putInt(KEY_POCKET_CHUNK, value).apply()

    // Audio output preferences (adapted from sriharshaguthikonda/NekoSpeak)
    // Audio stream for NekoSpeak's own preview playback: system_default | media | call | alarm | notification
    var audioStream: String
        get() = prefs.getString(KEY_AUDIO_STREAM, "media") ?: "media"
        set(value) = prefs.edit().putString(KEY_AUDIO_STREAM, value).apply()

    // Force loudspeaker when the call stream is selected (issue #19)
    var preferSpeakerForCallStream: Boolean
        get() = prefs.getBoolean(KEY_PREFER_SPEAKER_FOR_CALL_STREAM, false)
        set(value) = prefs.edit().putBoolean(KEY_PREFER_SPEAKER_FOR_CALL_STREAM, value).apply()

    // Kokoro generation mode: auto | streaming | batch
    override var kokoroGenerationMode: String
        get() = prefs.getString(KEY_KOKORO_MODE, "auto") ?: "auto"
        set(value) = prefs.edit().putString(KEY_KOKORO_MODE, value).apply()

    // Vietnamese dialect preference: "north", "central", or "south"
    // Default: "north" (Northern Hanoi dialect)
    override var vietnameseDialect: String
        get() = prefs.getString(KEY_VIETNAMESE_DIALECT, "north") ?: "north"
        set(value) = prefs.edit().putString(KEY_VIETNAMESE_DIALECT, value).apply()

    // Supertonic denoising steps: 5 (low/faster) to 12 (high/slower), default 8 (medium)
    override var supertonicSteps: Int
        get() = prefs.getInt(KEY_SUPERTONIC_STEPS, 8)
        set(value) = prefs.edit().putInt(KEY_SUPERTONIC_STEPS, value).apply()
}
