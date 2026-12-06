package com.nekospeak.tts.service

import android.content.Context
import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.util.Log
import com.nekospeak.tts.data.EngineSelection
import com.nekospeak.tts.data.DistributionModels
import com.nekospeak.tts.data.PrefsManager
import com.nekospeak.tts.data.ReaderVoices.normalizeLanguage
import com.nekospeak.tts.data.ReaderVoices.voiceIdToLanguageTag
import com.nekospeak.tts.data.ReaderVoices.voiceIdToLocale
import com.nekospeak.tts.engine.EngineFactory
import com.nekospeak.tts.engine.SynthesisCallbackPipeline
import com.nekospeak.tts.engine.TtsEngine
import com.nekospeak.tts.support.SupportLogStore
import java.util.Locale
import kotlinx.coroutines.runBlocking

/**
 * Owns one framework request, including ephemeral explicit/fallback engines and terminal callbacks.
 */
internal class FrameworkSynthesis(
    private val context: Context,
    private val prefsManager: PrefsManager,
    private val engines: ServiceEngines,
    private val playback: ForegroundPlayback,
    private val onLanguage: (String) -> Unit,
) {
    private companion object {
        const val TAG = "NekoTtsService"
        const val INIT_TIMEOUT_MS = 30_000L // Pocket cold initialization may take over 10 seconds.
    }

    private val currentEngine
        get() = engines.current

    private val reader = SelectedTextReader(context)
    @Volatile private var rendering: TtsEngine? = null

    fun close() = reader.close()

    @Volatile private var stopRequested = false
    @Volatile private var activePipeline: SynthesisCallbackPipeline? = null

    fun stop() {
        Log.d(TAG, "onStop called")
        stopRequested = true
        activePipeline?.stop()
        // Request engine to stop current generation
        rendering?.stop()
    }

    fun synthesize(
        request: SynthesisRequest,
        callback: SynthesisCallback,
    ) {
        val text = request.charSequenceText?.toString()
        if (text == null) {
            Log.e(TAG, "onSynthesizeText received null text")
            callback.error()
            return
        }
        val explicitModel = request.params.getString("${context.packageName}.modelId")
        val selectedModel = explicitModel ?: prefsManager.currentModel
        val savedVoice = prefsManager.currentVoice
        val preview = request.params.getString("${context.packageName}.previewVoice")
        val reqId = System.identityHashCode(request)
        Log.i(TAG, "[$reqId] onSynthesizeText received. Length: ${text.length} chars")

        stopRequested = false

        if (explicitModel != null && !DistributionModels.permitsExternalId(explicitModel)) {
            callback.error(TextToSpeech.ERROR_INVALID_REQUEST)
            callback.done()
            return
        }
        if (text.isBlank()) {
            Log.i(TAG, "[$reqId] Text is blank, done.")
            val sampleRate = currentEngine?.getSampleRate() ?: 16000
            callback.start(sampleRate, AudioFormat.ENCODING_PCM_16BIT, 1)
            callback.done()
            return
        }

        // Accessibility readers often submit English locale/voice even when the selected paragraph
        // is Tamil.
        // Private preview parameters still mean exactly the voice/model the app is auditioning.
        if (explicitModel == null && preview == null && reader.preferences.automatic) {
            runBlocking { readSelection(request, callback, text, reqId, selectedModel, savedVoice) }
            return
        }

        // An explicit legacy request owns its engine for this call. Never reuse a stale
        // currentEngine or overwrite the saved selection to service a one-shot request.
        val requestEngine = explicitModel?.let { id ->
            // Unlike saved settings this ID may come from another app. Do not pass arbitrary
            // file names or deprecated IDs (whose factory branch rewrites preferences).
            val candidate = com.nekospeak.tts.engine.EngineFactory.createRequestEngine(context, id)
            if (runCatching { runBlocking { candidate.initialize() } }.getOrDefault(false))
                candidate
            else {
                runCatching { candidate.release() }
                null
            }
        }
        try {
            if (explicitModel != null && requestEngine == null) {
                callback.error(TextToSpeech.ERROR_NOT_INSTALLED_YET)
                return
            }
            synthesizeSelected(
                request,
                callback,
                text,
                reqId,
                selectedModel,
                explicitModel != null,
                requestEngine,
            )
        } finally {
            rendering = null
            requestEngine?.release()
        }
    }

    private suspend fun readSelection(
        request: SynthesisRequest,
        callback: SynthesisCallback,
        text: String,
        reqId: Int,
        selected: String,
        saved: String,
    ) {
        var output: SynthesisCallbackPipeline? = null
        try {
            val live = engines.use(selected) { it?.getVoices().orEmpty() }
            val allowBasic = reader.preferences.basicFallback
            val runs = reader.runs(text)
            var previous: com.nekospeak.tts.data.ReaderVoiceChoice? = null
            for (run in runs) {
                check(!stopRequested)
                val segment = text.substring(run.start, run.end)
                // Parentheses delimit a language run; they are not part of its pronunciation.
                val spoken =
                    if (runs.size > 1) segment.trim { it.isWhitespace() || it in "()[]{}（）【】" }
                    else segment
                val spokenOffset = run.start + segment.indexOf(spoken)
                val lang =
                    reader.language(segment, request.language, saved)
                        ?: error("Unknown selection language")
                val basic = "basic:$lang"
                val neural =
                    reader.choices(lang, selected, request.voiceName, saved, live, previous)
                val choices =
                    if (allowBasic && (!DistributionModels.offlineOnly || lang in com.nekospeak.tts.data.SetupLanguages.codes))
                        neural + sequenceOf(com.nekospeak.tts.data.ReaderVoiceChoice(basic, basic))
                    else neural
                var spoke = false
                for ((id, voice) in choices) {
                    check(!stopRequested)
                    var sink: ReaderSpanSink? = null
                    try {
                        if (id == selected) engines.awaitLoading(INIT_TIMEOUT_MS)
                        engines.useRouted(
                            id,
                            {
                                if (id == basic)
                                    com.nekospeak.tts.engine.BasicReaderEngine(context, lang)
                                else EngineFactory.createRequestEngine(context, id)
                            },
                        ) { engine ->
                            if (engine == null) return@useRouted
                            check(!stopRequested)
                            rendering = engine
                            val rate = engine.getSampleRate()
                            require(rate > 0)
                            val pipeline =
                                output
                                    ?: SynthesisCallbackPipeline(
                                            callback,
                                            rate,
                                            enableNormalization = true,
                                        )
                                        .also {
                                            output = it
                                            activePipeline = it
                                            playback.start(reqId, text.take(80))
                                            it.start()
                                        }
                            val span = ReaderSpanSink(pipeline, rate, spokenOffset)
                            sink = span
                            pipeline.reportRange(run.start, run.end)
                            val tag =
                                if (id == basic) lang
                                else normalizeLanguage(voiceIdToLanguageTag(voice))
                            onLanguage(tag)
                            engine.synthesize(
                                com.nekospeak.tts.engine.SynthesisRequest(
                                    spoken,
                                    voice,
                                    (request.speechRate / 100f).coerceIn(.25f, 4f),
                                    tag,
                                    Locale.forLanguageTag(lang),
                                ) {
                                    stopRequested || pipeline.isCancelled()
                                },
                                span,
                            )
                            check(!stopRequested && !pipeline.isCancelled())
                            spoke = span.frames > 0
                            if (spoke)
                                previous = com.nekospeak.tts.data.ReaderVoiceChoice(id, voice)
                            if (spoke)
                                Log.i(
                                    TAG,
                                    "[$reqId] Reader route: requested=${request.language}, language=$lang, model=$id, voice=$voice, chars=${segment.length}, range=${run.start}:${run.end}, frames=${span.frames}",
                                )
                        }
                    } catch (e: Exception) {
                        if (
                            stopRequested ||
                                (sink?.frames ?: 0) > 0 ||
                                output?.isCancelled() == true
                        )
                            throw e
                        Log.w(TAG, "Reader model $id unavailable for $lang", e)
                    } finally {
                        rendering = null
                    }
                    if (spoke) break
                }
                check(spoke) { "No available voice produced speech for $lang" }
            }
            output?.done()
        } catch (e: Exception) {
            Log.w(TAG, "[$reqId] Read aloud did not finish", e)
            output?.error() ?: callback.error()
        } finally {
            activePipeline = null
            rendering = null
            if (output != null) playback.stop()
        }
    }

    private fun synthesizeSelected(
        request: SynthesisRequest,
        callback: SynthesisCallback,
        text: String,
        reqId: Int,
        selectedModel: String,
        explicit: Boolean,
        requestEngine: TtsEngine?,
    ) {
        runBlocking {
            if (!explicit) engines.awaitLoading(INIT_TIMEOUT_MS)
            engines.use(selectedModel) { current ->
                synthesizeReady(
                    request,
                    callback,
                    text,
                    reqId,
                    selectedModel,
                    if (explicit) requestEngine else current,
                )
            }
        }
    }

    private suspend fun synthesizeReady(
        request: SynthesisRequest,
        callback: SynthesisCallback,
        text: String,
        reqId: Int,
        selectedModel: String,
        engine: TtsEngine?,
        routedVoice: String? = null,
        savedVoice: String = prefsManager.currentVoice,
        routedLanguage: String? = null,
    ) {

        if (engine == null || !engine.isInitialized()) {
            if (
                selectedModel == com.nekospeak.tts.data.SpeechModelIdentity.PARADEE_ENGLISH_ID ||
                    com.nekospeak.tts.data.SpeechModelIdentity.from(selectedModel) ==
                        com.nekospeak.tts.data.SpeechModelIdentity.Kitten2 ||
                    selectedModel in setOf("phonon_40m_en","phonon_multi_onnx") ||
                    selectedModel in
                        setOf("reverb_q8", "mithi_tiny", "mithi_edge", "mithi_flash") ||
                    selectedModel in com.nekospeak.tts.data.SpeechModelIdentity.indicModels
            ) {
                callback.error(TextToSpeech.ERROR_NOT_INSTALLED_YET)
                callback.done()
                return
            }
            Log.e(TAG, "[$reqId] Engine not initialized — attempting fallback to bundled Piper")
            SupportLogStore.log(
                context,
                TAG,
                "Synthesis: primary engine not initialized, falling back to bundled Piper Amy Low",
            )
            // Fallback to the always-available bundled Piper engine so ebook readers
            // (MoonReader, ReadEra, etc.) don't see a TTS failure when the user's
            // selected engine models aren't downloaded yet.
            val fallbackEngine =
                try {
                    val piper = EngineFactory.createEngine(context, EngineSelection.BUNDLED_PIPER)
                    var initialized = false
                    try {
                        initialized = piper.initialize()
                        piper.takeIf { initialized }
                    } finally {
                        if (!initialized) piper.release()
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "[$reqId] Piper fallback also failed", t)
                    null
                }
            if (fallbackEngine == null) {
                Log.e(TAG, "[$reqId] No working engine available")
                SupportLogStore.log(
                    context,
                    TAG,
                    "Synthesis failed: no engine available (even Piper fallback)",
                )
                callback.error()
                return
            }
            // Use the fallback engine for this synthesis request
            val sampleRate = fallbackEngine.getSampleRate()
            Log.i(TAG, "[$reqId] Using Piper fallback (sr=$sampleRate)")
            val pipeline =
                SynthesisCallbackPipeline(callback, sampleRate, enableNormalization = true)
            activePipeline = pipeline
            playback.start(reqId, text.take(80))
            pipeline.start()
            try {
                val synthRequest =
                    com.nekospeak.tts.engine.SynthesisRequest(
                        text = text,
                        voice = "en_US-amy-low",
                        speed = (request.speechRate / 100f).coerceIn(0.25f, 4.0f),
                        language = "en-us",
                        locale = Locale.US,
                        isCancelled = { stopRequested || pipeline.isCancelled() },
                    )
                fallbackEngine.synthesize(synthRequest, pipeline)
                if (stopRequested || pipeline.isCancelled()) {
                    pipeline.error()
                } else {
                    pipeline.done()
                    Log.i(TAG, "[$reqId] Piper fallback synthesis complete")
                }
                playback.stop()
            } catch (e: Exception) {
                Log.e(TAG, "[$reqId] Piper fallback synthesis error", e)
                playback.stop()
                pipeline.error()
            } finally {
                if (activePipeline === pipeline) activePipeline = null
                runCatching { fallbackEngine.release() }
            }
            return
        }

        // Get speech parameters
        val speechRate = request.speechRate / 100f

        // Determine voice with proper fallback chain
        // NOTE: For Pocket-TTS, celebrity/cloned voices may not be in availableVoices yet
        // because they are loaded on-demand. We pass the saved voice to the engine and
        // let it handle on-demand loading with its own fallback to alba.
        val previewVoice = request.params.getString("${context.packageName}.previewVoice")
        val requestedVoice = previewVoice ?: request.voiceName
        val availableVoices = engine.getVoices()
        // Auditioning a missing Phonon voice must not sound like a successful clone.
        if (previewVoice != null && (selectedModel == "phonon_40m_en" || selectedModel == "phonon_multi_onnx") &&
            previewVoice !in availableVoices) {
            callback.error(TextToSpeech.ERROR_INVALID_REQUEST)
            callback.done()
            return
        }
        rendering = engine

        val voiceToUse =
            routedVoice
                ?: com.nekospeak.tts.data.synthesisVoice(
                    selectedModel,
                    requestedVoice,
                    availableVoices,
                    savedVoice,
                    { com.nekospeak.tts.data.PocketCloneFiles.exists(context.filesDir,it) },
                )

        // Use engine's sample rate instead of hardcoded value
        val sampleRate = engine.getSampleRate()

        // Track current language for cache eviction decisions
        val language =
            if (selectedModel.startsWith("basic:")) routedLanguage!!
            else normalizeLanguage(voiceIdToLanguageTag(voiceToUse ?: "af_heart"))
        onLanguage(language)

        Log.i(
            TAG,
            "[$reqId] Starting synthesis. Voice: $voiceToUse, Rate: $speechRate, SampleRate: $sampleRate, Language: $language",
        )
        SupportLogStore.log(
            context,
            TAG,
            "[$reqId] Synthesis voice=$voiceToUse model=$selectedModel",
        )
        // Capture the framework-side audio output route at synthesis time. NekoSpeak
        // returns PCM via SynthesisCallback; the actual stream/route is chosen by the
        // Android TTS framework, so this snapshot helps diagnose routing complaints
        // (e.g. audio going to the earpiece / call stream).
        // Addresses: https://github.com/siva-sub/NekoSpeak/issues/19
        SupportLogStore.log(
            context,
            TAG,
            "[$reqId] Audio route: ${com.nekospeak.tts.support.AudioDiagnostics.snapshot(context)}",
        )

        val pipeline = SynthesisCallbackPipeline(callback, sampleRate, enableNormalization = true)
        activePipeline = pipeline

        playback.start(reqId, text.take(80))

        pipeline.start()

        try {
            val synthRequest =
                com.nekospeak.tts.engine.SynthesisRequest(
                    text = text,
                    voice = voiceToUse,
                    speed = speechRate.coerceIn(0.25f, 4.0f),
                    language = language,
                    locale =
                        routedLanguage?.let { Locale.forLanguageTag(it) }
                            ?: voiceToUse?.let { voiceIdToLocale(it) },
                    isCancelled = { stopRequested || pipeline.isCancelled() },
                )
            engine.synthesize(synthRequest, pipeline)

            if (stopRequested || pipeline.isCancelled()) {
                Log.i(TAG, "[$reqId] Synthesis stopped by request")
                pipeline.error()
            } else {
                pipeline.done()
                Log.i(TAG, "[$reqId] Synthesis complete successfully")
            }
            playback.stop()
        } catch (e: Exception) {
            Log.e(TAG, "[$reqId] Synthesis error", e)
            playback.stop()
            pipeline.error()
        } finally {
            if (activePipeline === pipeline) {
                activePipeline = null
            }
        }
    }
}
