package com.nekospeak.tts.engine.supertonic

import com.nekospeak.tts.data.ModelArtifacts

import com.nekospeak.tts.data.EngineSettings
import com.nekospeak.tts.data.engineSettings

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.nekospeak.tts.engine.DevicePerformanceProfile
import com.nekospeak.tts.engine.OnnxRuntimeManager
import com.nekospeak.tts.engine.OnnxSessions
import com.nekospeak.tts.engine.SynthesisRequest
import com.nekospeak.tts.engine.TtsAudioSink
import com.nekospeak.tts.engine.TtsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.Random
import java.util.regex.Pattern

/**
 * Supertonic TTS engine (Supertone, MIT code / OpenRAIL-M model).
 *
 * Faithful Kotlin port of the official supertone-inc/supertonic inference
 * (`py/helper.py` + `java/Helper.java`). 99M parameters, 31 languages, 44.1kHz,
 * Official FP32 ONNX on 64-bit Android. All graphs and styles must match the pinned manifest.
 *
 * Inference pipeline (4 ONNX sessions):
 *   1. duration_predictor : {text_ids, style_dp, text_mask}            -> duration[bsz]
 *   2. text_encoder       : {text_ids, style_ttl, text_mask}           -> text_emb
 *   3. vector_estimator   : {noisy_latent, text_emb, style_ttl,
 *                            text_mask, latent_mask, current_step,
 *                            total_step}   (run `total_step` times)    -> denoised latent
 *   4. vocoder            : {latent}                                   -> wav[bsz, samples]
 *
 * References:
 *   - https://github.com/supertone-inc/supertonic
 *   - https://huggingface.co/Supertone/supertonic-3
 */
class SupertonicEngine(
    private val context: Context,
    private val prefs: EngineSettings = engineSettings(context),
    private val sessions: OnnxSessions = OnnxRuntimeManager,
    private val artifacts: ModelArtifacts = ModelArtifacts(context.filesDir),
) : TtsEngine {
    companion object {
        private const val TAG = "SupertonicEngine"

        /** Files relative to filesDir/supertonic/ */
        private const val MODELS_DIR = "supertonic/v3/onnx"
        private const val CFG_FILE = "tts.json"
        private const val VOICES_DIR = "supertonic/v3/voice_styles"

        private val MODEL_FILES =
            linkedMapOf(
                "dp" to listOf("duration_predictor.onnx"),
                "text_enc" to listOf("text_encoder.onnx"),
                "vector_est" to listOf("vector_estimator.onnx"),
                "vocoder" to listOf("vocoder.onnx"),
            )


        /** 31 supported languages (+ "na" language-agnostic fallback). */
        val SUPPORTED_LANGS = com.nekospeak.tts.data.SupertonicLocales.languages + "na"

        /** Built-in voice presets (M=male, F=female). */
        val BUILTIN_VOICES = listOf("M1", "M2", "M3", "M4", "M5", "F1", "F2", "F3", "F4", "F5")
    }

    private val ortEnv: OrtEnvironment get() = sessions.getEnvironment()
    private val sessionPrefix = "supertonic-${java.util.UUID.randomUUID()}"

    private var dpSession: OrtSession? = null
    private var textEncSession: OrtSession? = null
    private var vectorEstSession: OrtSession? = null
    private var vocoderSession: OrtSession? = null

    private var textProcessor: SupertonicTextProcessor? = null
    private var sampleRate: Int = 44100
    private var baseChunkSize: Int = 0
    private var chunkCompressFactor: Int = 0
    private var latentDim: Int = 0
    private var initialized = false

    @Volatile private var stopFlag = false

    override suspend fun initialize(): Boolean =
        withContext(Dispatchers.IO) {
            try {
                if(!android.os.Process.is64Bit())return@withContext false
                val dir = artifacts.resolve(MODELS_DIR)
                if (!dir.exists()) {
                    Log.w(TAG, "Model directory not found at ${dir.absolutePath}; download required.")
                    return@withContext false
                }

                // Refuse stale/unknown generations even when an old folder has familiar names.
                val v3=com.nekospeak.tts.data.Supertonic3Catalog
                if(!v3.parts.all{v3.valid(it,artifacts.resolve(it.path))}){Log.w(TAG,"Supertonic 3 weights or presets need an update in Manage models");return@withContext false}
                // Only the pinned official v3 graphs are valid.
                val threads = prefs.cpuThreads
                val resolved =
                    MODEL_FILES.mapValues { (_, candidates) ->
                        candidates.firstNotNullOfOrNull { c -> File(dir, c).takeIf { it.exists() } }
                    }
                for ((key, file) in resolved) {
                    if (file == null) {
                        Log.w(TAG, "Missing Supertonic model for '$key' (tried ${MODEL_FILES[key]})")
                        return@withContext false
                    }
                }
                dpSession = sessions.getOrCreateSession("$sessionPrefix-dp", resolved["dp"]!!, threads)
                textEncSession = sessions.getOrCreateSession("$sessionPrefix-text-enc", resolved["text_enc"]!!, threads)
                vectorEstSession = sessions.getOrCreateSession("$sessionPrefix-vector-est", resolved["vector_est"]!!, threads)
                vocoderSession = sessions.getOrCreateSession("$sessionPrefix-vocoder", resolved["vocoder"]!!, threads)

                val cfg = Gson().fromJson(File(dir, CFG_FILE).readText(), SupertonicConfig::class.java)
                sampleRate = cfg.ae.sample_rate
                baseChunkSize = cfg.ae.base_chunk_size
                chunkCompressFactor = cfg.ttl.chunk_compress_factor
                latentDim = cfg.ttl.latent_dim
                textProcessor = SupertonicTextProcessor(File(dir,"unicode_indexer.json").readText())
                Log.i(
                    TAG,
                    "Supertonic initialized: sampleRate=$sampleRate baseChunk=$baseChunkSize " +
                        "compress=$chunkCompressFactor latentDim=$latentDim",
                )
                initialized = true
                true
            } catch (t: Throwable) {
                Log.e(TAG, "Supertonic init failed", t)
                false
            }
        }

    override suspend fun synthesize(
        request: SynthesisRequest,
        sink: TtsAudioSink,
    ) {
        withContext(Dispatchers.Default) {
            stopFlag = false
            if (!initialized) {
                Log.w(TAG, "synthesize called before init")
                return@withContext
            }
            val dp = dpSession ?: return@withContext
            val textEnc = textEncSession ?: return@withContext
            val vectorEst = vectorEstSession ?: return@withContext
            val vocoder = vocoderSession ?: return@withContext
            val processor = textProcessor ?: return@withContext

            val lang = resolveLang(request)
            val name = request.voice?.substringBefore('@') ?: "M1"
            // A reader keeps its engine across paragraphs; parse the same JSON bank only once.
            val style = cachedStyle?.takeIf { it.first == name }?.second ?:
                checkNotNull(loadStyle(name)) { "No usable Supertonic style for $name" }.also {
                    cachedStyle?.second?.close(); cachedStyle = name to it
                }
            // Adaptive denoising steps: use the device performance profile unless the user
            // explicitly set a different value (supertonicSteps default = 8).
            val profile = DevicePerformanceProfile.getInstance()
            profile.probeIfCold()
            val userSteps = prefs.supertonicSteps
            val totalStep =
                if (userSteps == 8) {
                    // Default: use device-adaptive steps
                    profile.recommendedSupertonicSteps
                } else {
                    // User explicitly changed it
                    userSteps
                }
            val speed = request.speed.coerceIn(0.25f, 4.0f).let { if (it <= 0f) 1.05f else it }
            val maxChunkLen = if (lang in setOf("ko", "ja")) 120 else 300

            val chunks = SupertonicChunker.chunk(request.text, maxChunkLen)
            val rng = Random()

            for ((idx, chunkText) in chunks.withIndex()) {
                if (stopFlag || sink.isCancelled()) break
                if (chunkText.isBlank()) continue

                // Inter-chunk silence (matches upstream silence_duration between chunks)
                if (idx > 0) {
                    val silenceSamples = (0.3f * sampleRate).toInt()
                    if (silenceSamples > 0) {
                        val silence = FloatArray(silenceSamples)
                        if (!sink.onAudioAvailable(silence)) {
                            stopFlag = true
                            break
                        }
                    }
                }

                val chunkStartTime = System.currentTimeMillis()
                val audio =
                    inferSingle(
                        chunkText,
                        lang,
                        style,
                        totalStep,
                        speed,
                        processor,
                        dp,
                        textEnc,
                        vectorEst,
                        vocoder,
                        rng,
                    )
                val genMs = System.currentTimeMillis() - chunkStartTime
                // Record RTF for device-adaptive profiling (shared across all engines).
                val audioMs = (audio.size.toFloat() / sampleRate * 1000).toLong()
                if (audioMs > 0) {
                    DevicePerformanceProfile.getInstance().recordRtf(genMs, audioMs)
                }
                if (audio.isNotEmpty()) {
                    if (!sink.onAudioAvailable(audio)) {
                        stopFlag = true
                        break
                    }
                }
            }
        }
    }

    /** Run the 4-stage pipeline for one text chunk (bsz=1). */
    private fun inferSingle(
        text: String,
        lang: String,
        style: SupertonicStyle,
        totalStep: Int,
        speed: Float,
        processor: SupertonicTextProcessor,
        dp: OrtSession,
        textEnc: OrtSession,
        vectorEst: OrtSession,
        vocoder: OrtSession,
        rng: Random,
    ): FloatArray {
        val (textIds, textMask) = processor.process(text, lang)
        var textIdsT: OnnxTensor? = null
        var textMaskT: OnnxTensor? = null
        var dpResult: OrtSession.Result? = null
        var textEmbT: OnnxTensor? = null
        var textEncResult: OrtSession.Result? = null
        var noisyT: OnnxTensor? = null
        var latentMaskT: OnnxTensor? = null
        var textMask2T: OnnxTensor? = null
        var currentStepT: OnnxTensor? = null
        var totalStepT: OnnxTensor? = null
        var vectorEstResult: OrtSession.Result? = null
        var finalLatentT: OnnxTensor? = null
        var vocoderResult: OrtSession.Result? = null
        var hoistedLatentMaskT: OnnxTensor? = null
        var hoistedTextMask2T: OnnxTensor? = null

        try {
            textIdsT = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(textIds), longArrayOf(1, textIds.size.toLong()))
            textMaskT = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(textMask), longArrayOf(1, 1, (textMask.size).toLong()))

            // 1. Duration prediction -> [bsz]
            dpResult =
                dp.run(
                    mapOf(
                        "text_ids" to textIdsT,
                        "style_dp" to style.dpTensor,
                        "text_mask" to textMaskT,
                    ),
                )
            val duration = extractDuration(dpResult[0])

            // 2. Text encoding
            textEncResult =
                textEnc.run(
                    mapOf(
                        "text_ids" to textIdsT,
                        "style_ttl" to style.ttlTensor,
                        "text_mask" to textMaskT,
                    ),
                )
            textEmbT = textEncResult[0] as OnnxTensor

            // 3. Sample noisy latent from (duration / speed)
            val effDur = duration / speed
            val chunkSize = baseChunkSize * chunkCompressFactor
            val wavLenMax = (effDur * sampleRate).toLong().coerceAtLeast(1L)
            val latentLen = ((wavLenMax + chunkSize - 1) / chunkSize).toInt().coerceAtLeast(1)
            val ldim = latentDim * chunkCompressFactor
            val noisyLatent = sampleNoisyLatent(1, ldim, latentLen, rng)
            // latent_mask: for bsz=1 with a single text chunk, wav_len_max == wav_lengths[0],
            // so latent_lengths[0] == latentLen and the mask is all ones (matches upstream).
            val latentMask = FloatArray(latentLen) { 1.0f }

            val totalStepArr = FloatArray(1) { totalStep.toFloat() }
            totalStepT = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(totalStepArr), longArrayOf(1))
            // Hoist constant-content tensors out of the denoising loop: latent_mask, text_mask,
            // and total_step are identical on every step. Only noisy_latent + current_step change.
            hoistedLatentMaskT =
                OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(latentMask), longArrayOf(1, 1, latentLen.toLong()))
            hoistedTextMask2T =
                OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(textMask), longArrayOf(1, 1, textMask.size.toLong()))

            var xt = noisyLatent
            var xtShape = longArrayOf(1, ldim.toLong(), latentLen.toLong())

            // 4. Denoising loop
            for (step in 0 until totalStep) {
                if (stopFlag) break
                val currentStepArr = FloatArray(1) { step.toFloat() }
                currentStepT = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(currentStepArr), longArrayOf(1))
                noisyT = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(xt), xtShape)
                latentMaskT = hoistedLatentMaskT
                textMask2T = hoistedTextMask2T

                vectorEstResult =
                    vectorEst.run(
                        mapOf(
                            "noisy_latent" to noisyT,
                            "text_emb" to textEmbT,
                            "style_ttl" to style.ttlTensor,
                            "text_mask" to textMask2T,
                            "latent_mask" to latentMaskT,
                            "current_step" to currentStepT,
                            "total_step" to totalStepT,
                        ),
                    )
                // Update xt with denoised output (shape preserved).
                val denoised = (vectorEstResult[0] as OnnxTensor).floatBuffer
                xt = FloatArray(denoised.remaining()).also { denoised.get(it) }
                // xt shape may be re-read; keep xtShape consistent with output length.
                xtShape = longArrayOf(1, ldim.toLong(), (xt.size / ldim).toLong())

                // Close per-step tensors (noisy_latent + current_step change each step).
                // latentMaskT/textMask2T/totalStepT are hoisted and closed in the outer finally.
                currentStepT?.close()
                noisyT?.close()
                vectorEstResult?.close()
                currentStepT = null
                noisyT = null
                latentMaskT = null
                textMask2T = null
                vectorEstResult = null
            }

            // 5. Vocoder
            finalLatentT = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(xt), xtShape)
            vocoderResult = vocoder.run(mapOf("latent" to finalLatentT))
            val wavBuf = (vocoderResult[0] as OnnxTensor).floatBuffer
            return FloatArray(minOf(wavBuf.remaining().toLong(),wavLenMax).toInt()).also { wavBuf.get(it) }
        } finally {
            runCatching { textIdsT?.close() }
            runCatching { textMaskT?.close() }
            runCatching { dpResult?.close() }
            runCatching { textEncResult?.close() }
            // textEmbT is owned by textEncResult; do not close separately.
            runCatching { currentStepT?.close() }
            runCatching { noisyT?.close() }
            runCatching { latentMaskT?.close() }
            runCatching { textMask2T?.close() }
            runCatching { vectorEstResult?.close() }
            runCatching { totalStepT?.close() }
            runCatching { finalLatentT?.close() }
            runCatching { vocoderResult?.close() }
            // Close the hoisted constant tensors (outlive the loop).
            runCatching { hoistedLatentMaskT?.close() }
            runCatching { hoistedTextMask2T?.close() }
        }
    }

    /** Box-Muller standard normal sample, flattened row-major [ldim][latentLen] -> [t*d + d]. */
    private fun sampleNoisyLatent(
        bsz: Int,
        ldim: Int,
        latentLen: Int,
        rng: Random,
    ): FloatArray {
        // upstream: np.random.randn(bsz, ldim, latentLen) row-major [bsz, ldim, latentLen]
        val out = FloatArray(bsz * ldim * latentLen)
        var i = 0
        while (i < out.size) {
            val u1 = maxOf(1e-10, rng.nextDouble())
            val u2 = rng.nextDouble()
            val r = Math.sqrt(-2.0 * Math.log(u1)).toFloat()
            out[i] = (r * Math.cos(2.0 * Math.PI * u2)).toFloat()
            if (i + 1 < out.size) out[i + 1] = (r * Math.sin(2.0 * Math.PI * u2)).toFloat()
            i += 2
        }
        return out
    }

    /** Extract per-utterance duration scalar from dp output. Handles [bsz] or [1][bsz]. */
    private fun extractDuration(tensor: ai.onnxruntime.OnnxValue): Float =
        try {
            val v = (tensor as OnnxTensor).getValue()
            when (v) {
                is FloatArray -> v[0]
                is Array<*> -> (v[0] as FloatArray)[0]
                else -> 1.0f
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not extract duration, defaulting to 1.0", e)
            1.0f
        }

    /** Resolve a NekoSpeak language/locale to a Supertonic ISO code. */
    private fun resolveLang(request: SynthesisRequest): String {
        val raw =
            request.language
                .lowercase()
                .substringBefore('-')
                .substringBefore('_')
                .trim()
        return when (raw) {
            "a" -> "en"

            "zh", "cmn" -> "na"

            // Supertonic has no Mandarin code; use language-agnostic fallback
            "iw" -> "na"

            "" -> "en"

            else -> if (raw in SUPPORTED_LANGS) raw else "na"
        }
    }

    /**
     * Load an official v3 preset or a user-created style without consulting obsolete binary banks.
     */
    private fun loadStyle(voiceId: String): SupertonicStyle? {
        return try {
            val styleName = voiceId.removePrefix("supertonic_").removePrefix("supertonic")
            if (!Regex("[A-Za-z0-9_-]{1,100}").matches(voiceId)) return null
            val resolved = styleName

            // 2. Try individual JSON files (official HF assets)
            val builtinFile = artifacts.resolve("$VOICES_DIR/$resolved.json")
            if (builtinFile.exists()) {
                return SupertonicStyle.load(builtinFile.readText(), ortEnv)
            }

            // 3. Try custom Voice Builder JSON
            val customFile = artifacts.resolve("supertonic/custom_styles/$voiceId.json")
            if (customFile.exists()) {
                return SupertonicStyle.load(customFile.readText(), ortEnv)
            }

            // 4. Fallback to first available voice
            Log.w(TAG, "Voice style '$voiceId' not found in any format; trying ${BUILTIN_VOICES.first()}")
            val fallbackJson = artifacts.resolve("$VOICES_DIR/${BUILTIN_VOICES.first()}.json")
            if (fallbackJson.exists()) {
                return SupertonicStyle.load(fallbackJson.readText(), ortEnv)
            }
            null
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load voice style '$voiceId'", t)
            null
        }
    }

    private var cachedStyle: Pair<String, SupertonicStyle>? = null

    override fun getSampleRate(): Int = sampleRate

    override fun getVoices(): List<String> = BUILTIN_VOICES.flatMap { com.nekospeak.tts.data.SupertonicLocales.aliases("supertonic_$it") }

    override fun isInitialized(): Boolean = initialized

    override fun stop() {
        stopFlag = true
    }

    override fun release() {
        cachedStyle?.second?.close(); cachedStyle = null
        sessions.releaseSession("$sessionPrefix-dp")
        sessions.releaseSession("$sessionPrefix-text-enc")
        sessions.releaseSession("$sessionPrefix-vector-est")
        sessions.releaseSession("$sessionPrefix-vocoder")
        initialized = false
    }
}

/** Config parsed from tts.json: {ae:{sample_rate, base_chunk_size}, ttl:{chunk_compress_factor, latent_dim}}. */
data class SupertonicConfig(
    val ae: AeConfig = AeConfig(),
    val ttl: TtlConfig = TtlConfig(),
) {
    data class AeConfig(
        val sample_rate: Int = 44100,
        val base_chunk_size: Int = 0,
    )

    data class TtlConfig(
        val chunk_compress_factor: Int = 1,
        val latent_dim: Int = 0,
    )
}
