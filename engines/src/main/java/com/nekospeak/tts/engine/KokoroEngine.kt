package com.nekospeak.tts.engine

import com.nekospeak.tts.data.ModelArtifacts

import com.nekospeak.tts.data.EngineSettings
import com.nekospeak.tts.data.engineSettings

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.util.Log
import com.nekospeak.tts.data.KokoroVoiceCatalog
import com.nekospeak.tts.engine.kitten.KittenSupport
import com.nekospeak.tts.engine.kokoro.KokoroPipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.LongBuffer
import java.util.LinkedHashMap
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

class KokoroEngine(
    private val context: Context,
    private val prefs: EngineSettings = engineSettings(context),
    private val sessions: OnnxSessions = OnnxRuntimeManager,
    private val artifacts: ModelArtifacts = ModelArtifacts(context.filesDir),
) : TtsEngine {
    companion object {
        private const val TAG = "KokoroEngine"
        const val SAMPLE_RATE = 24000
        const val MAX_TOKENS = 150 // Increased to 150 for better context and fewer gaps
        const val STYLE_DIM = 256
        private const val MAX_SHARED_VOICE_CACHE = 3

        // Kokoro files - downloaded by ModelRepository to filesDir root
        private const val MODEL_KOKORO_ASSET = "kokoro/kokoro-v1.0.int8.onnx" // For assets fallback (not bundled)
        private const val MODEL_KOKORO_FILE = ModelArtifacts.KOKORO_MODEL // Match ModelRepository download path
        private const val VOICES_KOKORO_ASSET = ModelArtifacts.KOKORO_VOICES // Match ModelRepository download path

        // Kitten Assets - downloaded by ModelRepository to filesDir root
        private const val MODEL_KITTEN_ASSET = "kitten/kitten_tts_nano_v0_8.onnx" // For assets fallback (not bundled)
        private const val MODEL_KITTEN_FILE = ModelArtifacts.KITTEN_MODEL // Match ModelRepository (v0.8 int8)
        private const val VOICES_KITTEN_ASSET = ModelArtifacts.KITTEN_VOICES // Match ModelRepository download path
        private const val CONFIG_KITTEN_FILE = ModelArtifacts.KITTEN_CONFIG // voice_aliases + speed_priors

        @Volatile private var sharedPhonemizer: Phonemizer? = null
        private val phonemizerLock = Any()

        private val sharedVoiceCache =
            object : LinkedHashMap<String, FloatArray>(8, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?): Boolean =
                    size > MAX_SHARED_VOICE_CACHE
            }
    }

    private var initialized = false
    private var currentVoice = KokoroVoiceCatalog.DEFAULT_VOICE_ID
    private var currentModelInfo = Triple(MODEL_KOKORO_ASSET, MODEL_KOKORO_FILE, VOICES_KOKORO_ASSET)

    private var inputIdsName = "input_ids"
    private var styleName = "style"
    private var speedName = "speed"
    private var useIntSpeed = false

    private var availableVoices = mutableListOf<String>()

    private var phonemizer: Phonemizer? = null
    private var kittenConfig: KittenSupport.KittenConfig = KittenSupport.KittenConfig.EMPTY

    @Volatile private var stopFlag = false

    override suspend fun synthesize(
        request: SynthesisRequest,
        sink: TtsAudioSink,
    ) {
        withContext(Dispatchers.Default) {
            stopFlag = false

            val sessionKey = if (currentModelInfo.first.contains("kitten")) "kokoro-kitten" else "kokoro"
            val session =
                sessions.getSession(sessionKey)
                    ?: throw IllegalStateException("Not initialized")
            val phonemizer = phonemizer ?: throw IllegalStateException("Phonemizer not initialized")

            val cancelled: () -> Boolean = { stopFlag || sink.isCancelled() || request.isCancelled() }

            try {
                val sentenceBuffer =
                    SentenceBuffer(
                        minChars = 20,
                        maxChars = 250,
                        onSentence = { /* collected below */ },
                    )
                val sentences = sentenceBuffer.split(request.text)

                Log.d(TAG, "Input split into ${sentences.size} chunks. First chunk len: ${sentences.getOrNull(0)?.length ?: 0}")

                val requestedVoiceName = kittenConfig.resolveVoice(request.voice ?: currentVoice)
                var voiceName: String
                var voiceData: FloatArray
                try {
                    voiceData = getCachedVoice(requestedVoiceName) ?: loadVoice(requestedVoiceName)
                    voiceName = requestedVoiceName
                    currentVoice = requestedVoiceName
                } catch (e: Exception) {
                    Log.w(TAG, "Requested voice '$requestedVoiceName' unavailable, falling back", e)
                    val fallbackVoice =
                        when {
                            getCachedVoice(currentVoice) != null -> currentVoice
                            availableVoices.isNotEmpty() -> availableVoices.first()
                            else -> requestedVoiceName
                        }
                    voiceData = getCachedVoice(fallbackVoice) ?: loadVoice(fallbackVoice)
                    voiceName = fallbackVoice
                    currentVoice = fallbackVoice
                }
                val numVectors = voiceData.size / STYLE_DIM

                val isKitten = currentModelInfo.first.contains("kitten")

                val finalSpeed =
                    if (isKitten) {
                        // Upstream: speed * speed_priors[voice] (config.json)
                        kittenConfig.applySpeedPrior(voiceName, request.speed.coerceIn(0.25f, 4.0f))
                    } else {
                        request.speed.coerceIn(0.25f, 4.0f)
                    }

                val generationMode =
                    if (isKitten) {
                        "streaming"
                    } else {
                        prefs.kokoroGenerationMode.lowercase()
                    }
                val useBatchMode =
                    when (generationMode) {
                        "batch" -> true

                        "streaming" -> false

                        // 'auto': prefer streaming for real-time ebook reading.
                        // Streaming delivers the first audio chunk in ~1s vs ~5-15s for batch.
                        // Only use batch for very short text (single sentences) where
                        // the quality benefit outweighs the negligible latency difference.
                        else -> !isKitten && request.text.length < 50
                    }

                Log.d(
                    TAG,
                    "Generating with speed=$finalSpeed model=${if (isKitten) "Kitten" else "Kokoro"} mode=${if (useBatchMode) "batch" else "streaming"}",
                )

                val prefTokenSize = prefs.streamTokenSize
                val maxTokenLimit = if (isKitten) 400 else MAX_TOKENS
                val userMaxTokens =
                    if (prefTokenSize > 0) {
                        prefTokenSize.coerceIn(64, maxTokenLimit)
                    } else {
                        maxTokenLimit
                    }
                // Probe device performance for adaptive initial chunk sizing.
                val perfProfile = DevicePerformanceProfile.getInstance()
                perfProfile.probeIfCold()

                var dynamicMaxTokens =
                    if (useBatchMode) {
                        userMaxTokens
                    } else if (isKitten) {
                        minOf(userMaxTokens, 220)
                    } else {
                        // Adaptive initial chunk: small on slow devices for fast first audio,
                        // larger on fast devices for throughput. Grows via ChunkPerformanceTracker.
                        minOf(userMaxTokens, perfProfile.recommendedKokoroInitialChunk)
                    }

                val perf = ChunkPerformanceTracker()
                val currentBatchTokens = ArrayList<Int>(dynamicMaxTokens)

                // Phoneme-string length of the tokens currently batched. Kokoro picks its
                // style row as `pack[len(ps)-1]` (upstream KPipeline.infer), so the length
                // that matters is the phoneme string actually fed to the model — not the
                // token count, which drops unknown characters and therefore differs.
                var currentBatchStyleLen = 0
                val bufferedAudio = if (useBatchMode) ArrayList<FloatArray>() else null

                coroutineScope {
                    val tokenChannel = Channel<Pair<List<Int>, Int>>(capacity = 8)
                    val audioChannel = if (useBatchMode) null else Channel<FloatArray>(capacity = 8)

                    suspend fun emitAudio(audio: FloatArray) {
                        if (audio.isEmpty()) return
                        if (useBatchMode) {
                            bufferedAudio?.add(audio)
                        } else {
                            audioChannel?.send(audio)
                        }
                    }

                    suspend fun flushCurrentBatch(isFinal: Boolean) {
                        if (currentBatchTokens.isEmpty() || !isActive || cancelled()) {
                            return
                        }

                        val result =
                            processBatch(
                                currentBatchTokens,
                                sessions.getEnvironment(),
                                session,
                                voiceData,
                                numVectors,
                                finalSpeed,
                                useIntSpeed,
                                trimTail = isFinal || useBatchMode,
                                styleRow = KokoroPipeline.styleRowFor(currentBatchStyleLen, numVectors),
                            )

                        emitAudio(result.audio)
                        perf.record(result.rtf)
                        // Feed the shared device performance profile for cross-engine adaptation.
                        val audioMs = (result.audio.size.toFloat() / SAMPLE_RATE * 1000).toLong()
                        if (audioMs > 0 && result.rtf > 0) {
                            DevicePerformanceProfile.getInstance().recordRtf(
                                (result.rtf * audioMs).toLong(),
                                audioMs,
                            )
                        }

                        if (!useBatchMode) {
                            dynamicMaxTokens = tuneChunkSize(dynamicMaxTokens, userMaxTokens, perf.average(), isKitten)
                            Log.d(TAG, "Adaptive chunk update: avgRtf=${"%.2f".format(perf.average())} nextMax=$dynamicMaxTokens")
                        }

                        currentBatchTokens.clear()
                        currentBatchStyleLen = 0
                    }

                    val writer =
                        if (!useBatchMode) {
                            launch(Dispatchers.IO) {
                                for (chunk in audioChannel!!) {
                                    if (cancelled() || !isActive) break
                                    val proceed = sink.onAudioAvailable(chunk)
                                    if (!proceed) {
                                        stopFlag = true
                                        break
                                    }
                                }
                            }
                        } else {
                            null
                        }

                    val producer =
                        launch(Dispatchers.Default) {
                            try {
                                for (sentence in sentences) {
                                    if (sentence.isBlank()) continue
                                    if (!isActive || cancelled()) break

                                    val startG2p = System.currentTimeMillis()
                                    if (isKitten) {
                                        // Kitten v0.8 contract (upstream KittenTTS_1_Onnx._prepare_inputs):
                                        // RAW eSpeak en-us phonemes → TextCleaner ids → framing [0]+ids+[10,0].
                                        // The misaki pipeline must NOT touch this path — different inventory.
                                        val raw = phonemizer.rawEspeak(sentence, "en-us")
                                        val tokens = KittenSupport.tokensFromPhonemes(raw)
                                        // Upstream: ref_id = min(len(text), rows-1)
                                        Log.d(TAG, "G2P time: ${System.currentTimeMillis() - startG2p}ms for ${tokens.size} tokens")
                                        if (tokens.isNotEmpty()) {
                                            tokenChannel.send(tokens to sentence.length)
                                        }
                                    } else {
                                        val phonemeLanguage =
                                            request.language.ifBlank {
                                                KokoroLanguageResolver.languageForVoiceId(voiceName)
                                            }
                                        Log.v(TAG, "Using phonemizer language '$phonemeLanguage' for voice '$voiceName'")
                                        val phonemes = phonemizer.phonemize(sentence, phonemeLanguage)
                                        Log.d(TAG, "G2P time: ${System.currentTimeMillis() - startG2p}ms for ${phonemes.length} phonemes")
                                        // Upstream splits phoneme strings longer than 510 at
                                        // punctuation boundaries (KPipeline.waterfall_last) so each
                                        // model call stays inside the context window. Each chunk is
                                        // its own model call with its own style row.
                                        for (chunkPhonemes in KokoroPipeline.chunk(phonemes)) {
                                            val ids = phonemizer.tokenize(chunkPhonemes)
                                            if (ids.isNotEmpty()) {
                                                tokenChannel.send(ids to chunkPhonemes.length)
                                            }
                                        }
                                    }
                                }
                            } finally {
                                tokenChannel.close()
                            }
                        }

                    try {
                        for ((tokens, styleLen) in tokenChannel) {
                            if (cancelled() || !isActive) break

                            if (isKitten) {
                                // One model call per sentence chunk — upstream semantic. Tokens are
                                // pre-framed ([0]+ids+[10,0]) so processBatch must not re-pad.
                                if (tokens.size > 3) {
                                    val result =
                                        processBatch(
                                            tokens,
                                            sessions.getEnvironment(),
                                            session,
                                            voiceData,
                                            numVectors,
                                            finalSpeed,
                                            useIntSpeed,
                                            trimTail = true,
                                            preFramed = true,
                                            styleRow = KittenSupport.styleRowFor(styleLen, numVectors),
                                        )
                                    emitAudio(result.audio)
                                    perf.record(result.rtf)
                                    val audioMs = (result.audio.size.toFloat() / SAMPLE_RATE * 1000).toLong()
                                    if (audioMs > 0 && result.rtf > 0) {
                                        DevicePerformanceProfile.getInstance().recordRtf((result.rtf * audioMs).toLong(), audioMs)
                                    }
                                }
                                continue
                            }

                            // Kokoro: batch WHOLE sentences only. Upstream computes one style
                            // row per model call from the phoneme string it feeds
                            // (pack[len(ps)-1]); splitting a sentence across calls would make
                            // that index wrong for the second half.
                            val batchLimit = minOf(dynamicMaxTokens, KokoroPipeline.MAX_PHONEMES)
                            if (currentBatchTokens.isNotEmpty() && currentBatchStyleLen + styleLen > batchLimit) {
                                flushCurrentBatch(isFinal = false)
                            }
                            currentBatchTokens.addAll(tokens)
                            currentBatchStyleLen += styleLen
                            if (currentBatchStyleLen >= batchLimit) {
                                flushCurrentBatch(isFinal = false)
                            }
                        }

                        if (currentBatchTokens.isNotEmpty() && isActive && !cancelled()) {
                            flushCurrentBatch(isFinal = true)
                        }

                        if (useBatchMode && bufferedAudio != null && isActive && !cancelled()) {
                            Log.d(TAG, "Buffered batch playback: ${bufferedAudio.size} chunks")
                            for (chunk in bufferedAudio) {
                                if (cancelled() || !isActive) break
                                val proceed = sink.onAudioAvailable(chunk)
                                if (!proceed) {
                                    stopFlag = true
                                    break
                                }
                            }
                        }
                    } finally {
                        audioChannel?.close()
                    }

                    producer.join()
                    writer?.join()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Generation failed", e)
                throw e
            }
        }
    }

    override suspend fun initialize(): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val modelName = prefs.currentModel
                val threads = prefs.cpuThreads

                Log.i(TAG, "Initializing Engine. Model: $modelName, Threads: $threads")

                // Select model files - Kokoro is downloaded to filesDir, Kitten might be bundled
                val isKitten = (modelName == "kitten_nano")
                currentModelInfo =
                    if (isKitten) {
                        Triple(MODEL_KITTEN_ASSET, MODEL_KITTEN_FILE, VOICES_KITTEN_ASSET)
                    } else {
                        Triple(MODEL_KOKORO_ASSET, MODEL_KOKORO_FILE, VOICES_KOKORO_ASSET)
                    }

                val (modelAsset, modelFileName, voicesAssetOrFile) = currentModelInfo

                val cachedPhonemizer = synchronized(phonemizerLock) { sharedPhonemizer }
                if (cachedPhonemizer != null) {
                    phonemizer = cachedPhonemizer
                } else {
                    val newPhonemizer = Phonemizer(context.applicationContext, prefs)
                    newPhonemizer.load()
                    synchronized(phonemizerLock) {
                        if (sharedPhonemizer == null) {
                            sharedPhonemizer = newPhonemizer
                        }
                        phonemizer = sharedPhonemizer
                    }
                }

                // Model file path - Kokoro downloads to filesDir root, Kitten to kitten subfolder
                val modelFile = artifacts.resolve(modelFileName)

                // Kitten v0.8 bundle config (voice_aliases + speed_priors). Absent ⇒ EMPTY
                // (aliases resolve to themselves, speed passes through) — never fatal.
                kittenConfig =
                    if (isKitten) {
                        val cfgFile = artifacts.resolve(CONFIG_KITTEN_FILE)
                        if (cfgFile.exists()) {
                            KittenSupport.parseConfig(cfgFile.readText()) ?: KittenSupport.KittenConfig.EMPTY
                        } else {
                            Log.w(TAG, "$CONFIG_KITTEN_FILE missing — aliases/speed priors disabled")
                            KittenSupport.KittenConfig.EMPTY
                        }
                    } else {
                        KittenSupport.KittenConfig.EMPTY
                    }

                if (!modelFile.exists() || modelFile.length() < 10 * 1024 * 1024) {
                    // Try to extract from assets (works for bundled models like Kitten)
                    try {
                        Log.i(TAG, "Extracting model $modelFileName from assets...")
                        context.assets.open(modelAsset).use { input ->
                            modelFile.outputStream().use { output ->
                                input.copyTo(output, bufferSize = 8192)
                            }
                        }
                    } catch (e: Exception) {
                        // Not bundled - should be downloaded via ModelRepository
                        Log.e(TAG, "Model not found: $modelFileName. Download required via Settings.")
                        return@withContext false
                    }
                }

                // Scan voices - try filesDir first (downloaded), then assets (bundled)
                availableVoices.clear()
                val voicesFile = artifacts.resolve(voicesAssetOrFile)

                val voicesInput: java.io.InputStream =
                    if (voicesFile.exists()) {
                        Log.i(TAG, "Loading voices from downloaded file: ${voicesFile.absolutePath}")
                        voicesFile.inputStream()
                    } else {
                        // Try assets (for bundled models)
                        try {
                            Log.i(TAG, "Loading voices from assets: $voicesAssetOrFile")
                            context.assets.open(voicesAssetOrFile)
                        } catch (e: Exception) {
                            Log.e(TAG, "Voices not found: $voicesAssetOrFile. Download required via Settings.")
                            return@withContext false
                        }
                    }

                voicesInput.use { fis ->
                    ZipInputStream(fis).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (entry.name.endsWith(".npy")) {
                                availableVoices.add(entry.name.removeSuffix(".npy"))
                            }
                            entry = zis.nextEntry
                        }
                    }
                }
                availableVoices.sort()
                Log.i(TAG, "Found ${availableVoices.size} voices")

                val sessionKey = if (isKitten) "kokoro-kitten" else "kokoro"
                val ortSession = sessions.getOrCreateSession(sessionKey, modelFile, threads)

                // Session reuse is process-wide; these binding fields belong to this engine instance.
                val inputNames = ortSession.inputNames
                inputIdsName = if ("input_ids" in inputNames) "input_ids" else "tokens"
                val speedInfo = ortSession.inputInfo["speed"]?.info
                useIntSpeed = speedInfo is TensorInfo &&
                    (speedInfo.type == OnnxJavaType.INT32 || speedInfo.type == OnnxJavaType.INT64)

                // Reset voice selection if needed
                currentVoice = prefs.currentVoice
                if (currentVoice !in availableVoices && availableVoices.isNotEmpty()) {
                    currentVoice = availableVoices[0]
                    prefs.currentVoice = currentVoice // Update pref
                }

                Log.i(TAG, "Loading saved voice: $currentVoice")
                loadVoice(currentVoice)

                initialized = true
                true
            } catch (e: Throwable) {
                Log.e(TAG, "Init CRITICAL FAILURE", e)
                e.printStackTrace()
                false
            }
        }

    private fun loadVoice(name: String): FloatArray {
        getCachedVoice(name)?.let { return it }
        val voicesAssetOrFile = currentModelInfo.third

        // Try filesDir first (downloaded), then assets (bundled)
        val voicesFile = artifacts.resolve(voicesAssetOrFile)
        if (voicesFile.exists()) {
            ZipFile(voicesFile).use { zip ->
                val entry = zip.getEntry("$name.npy") ?: throw IllegalArgumentException("Voice $name not found")
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                val floats = parseNpyFloatArray(bytes)
                putCachedVoice(name, floats)
                return floats
            }
        }

        context.assets.open(voicesAssetOrFile).use { fis ->
            ZipInputStream(fis).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name == "$name.npy") {
                        val bytes = zis.readBytes()
                        val floats = parseNpyFloatArray(bytes)
                        putCachedVoice(name, floats)
                        return floats
                    }
                    entry = zis.nextEntry
                }
            }
        }
        throw IllegalArgumentException("Voice $name not found")
    }

    private fun getCachedVoice(name: String): FloatArray? {
        val key = voiceCacheKey(name)
        return synchronized(sharedVoiceCache) { sharedVoiceCache[key] }
    }

    private fun putCachedVoice(
        name: String,
        data: FloatArray,
    ) {
        val key = voiceCacheKey(name)
        synchronized(sharedVoiceCache) {
            sharedVoiceCache[key] = data
        }
    }

    private fun voiceCacheKey(name: String): String {
        val voicesAssetOrFile = currentModelInfo.third
        val voicesFile = artifacts.resolve(voicesAssetOrFile)
        val source = if (voicesFile.exists()) voicesFile.absolutePath else "asset:$voicesAssetOrFile"
        return "${currentModelInfo.second}|$source|$name"
    }

    private fun parseNpyFloatArray(bytes: ByteArray): FloatArray {
        if (bytes.size < 10) throw IllegalStateException("Invalid NPY payload")

        val offset =
            if (bytes[0] == 0x93.toByte() && String(bytes, 1, 5) == "NUMPY") {
                val headerLen = (bytes[8].toInt() and 0xFF) or ((bytes[9].toInt() and 0xFF) shl 8)
                10 + headerLen
            } else {
                128
            }

        if (offset >= bytes.size) throw IllegalStateException("Bad NPY file")
        val dataBytes = bytes.copyOfRange(offset, bytes.size)
        val buffer = ByteBuffer.wrap(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(dataBytes.size / 4) { buffer.float }
    }

    override fun getSampleRate(): Int = SAMPLE_RATE

    override fun getVoices(): List<String> = availableVoices

    override fun release() {
        initialized = false
    }

    override fun isInitialized(): Boolean = initialized

    override fun stop() {
        stopFlag = true
        Log.d(TAG, "Stop requested")
    }

    private data class BatchResult(
        val audio: FloatArray,
        val rtf: Float,
    )

    private class ChunkPerformanceTracker {
        private val recentRtf = ArrayDeque<Float>()
        private val maxSamples = 8

        fun record(rtf: Float) {
            if (!rtf.isFinite()) return
            recentRtf.addLast(rtf)
            if (recentRtf.size > maxSamples) {
                recentRtf.removeFirst()
            }
        }

        fun average(): Float {
            if (recentRtf.isEmpty()) return 1.0f
            return recentRtf.sum() / recentRtf.size
        }
    }

    private fun processBatch(
        tokens: List<Int>,
        env: OrtEnvironment,
        session: OrtSession,
        voiceData: FloatArray,
        numVectors: Int,
        speed: Float,
        useIntSpeed: Boolean,
        trimTail: Boolean,
        preFramed: Boolean = false,
        styleRow: Int = -1,
    ): BatchResult {
        val startTime = System.currentTimeMillis()
        // Kokoro: wrap with pad tokens. Kitten (preFramed): upstream already framed
        // as [0]+ids+[10,0] in KittenSupport.tokensFromPhonemes — pass through untouched.
        val inputIds: LongArray =
            if (preFramed) {
                LongArray(tokens.size) { tokens[it].toLong() }
            } else {
                LongArray(tokens.size + 2).also { arr ->
                    arr[0] = 0
                    tokens.forEachIndexed { i, t -> arr[i + 1] = t.toLong() }
                    arr[arr.size - 1] = 0
                }
            }

        // Style row. Upstream picks it from the length of the phoneme string handed to the
        // model: `model(ps, pack[len(ps)-1], speed)` — see KokoroPipeline.styleRowFor and
        // KittenSupport.styleRowFor (Kitten instead uses min(len(text), rows-1)). The
        // caller computes it; -1 only happens for legacy call sites.
        val styleIdx =
            if (styleRow >= 0) {
                styleRow.coerceIn(0, numVectors - 1)
            } else {
                tokens.size.coerceIn(0, numVectors - 1)
            }
        val offset = styleIdx * STYLE_DIM
        val style = voiceData.sliceArray(offset until offset + STYLE_DIM)

        val inputIdsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(inputIds), longArrayOf(1, inputIds.size.toLong()))
        val styleTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(style), longArrayOf(1, STYLE_DIM.toLong()))

        val speedTensor =
            if (useIntSpeed) {
                val intSpeed = (speed + 0.5f).toInt().coerceAtLeast(1)
                OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(intSpeed)), longArrayOf(1))
            } else {
                OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(speed)), longArrayOf(1))
            }

        val inputs =
            mapOf(
                inputIdsName to inputIdsTensor,
                styleName to styleTensor,
                speedName to speedTensor,
            )

        val outputs = session.run(inputs)
        val audioTensor = outputs[0] as OnnxTensor
        val floatBuffer = audioTensor.floatBuffer
        val audioData = FloatArray(floatBuffer.remaining())
        floatBuffer.get(audioData)

        val genTimeMs = System.currentTimeMillis() - startTime

        // Model Specific Trimming
        val finalAudio =
            if (currentModelInfo.first.contains("kitten")) {
                val trimStart = 0
                val trimEnd = 4000
                val minLen = trimStart + trimEnd + 2400

                if (audioData.size > minLen) {
                    audioData.sliceArray(trimStart until (audioData.size - trimEnd))
                } else {
                    audioData
                }
            } else {
                if (!trimTail) {
                    // For non-final chunks keep full tail to avoid perceived cutoffs.
                    audioData
                } else {
                    // Kokoro trimming: Scan from end for first significant sample
                    var lastIndex = audioData.lastIndex
                    while (lastIndex > 0 && kotlin.math.abs(audioData[lastIndex]) < 0.001f) {
                        lastIndex--
                    }
                    lastIndex = (lastIndex + 1200).coerceAtMost(audioData.lastIndex)

                    if (lastIndex < audioData.lastIndex) {
                        audioData.sliceArray(0..lastIndex)
                    } else {
                        audioData
                    }
                }
            }

        val audioDurationSec = finalAudio.size.toFloat() / SAMPLE_RATE
        val safeDurationSec = audioDurationSec.coerceAtLeast(0.001f)
        val rtf = genTimeMs.toFloat() / (safeDurationSec * 1000f)

        Log.d(TAG, "Batch Processed: ${tokens.size} tokens -> ${audioDurationSec}s (Trimmed from ${audioData.size}) in ${genTimeMs}ms")

        inputIdsTensor.close()
        styleTensor.close()
        speedTensor.close()
        audioTensor.close() // Close extracted tensor
        outputs.close()

        return BatchResult(finalAudio, rtf)
    }

    private fun tuneChunkSize(
        current: Int,
        max: Int,
        avgRtf: Float,
        isKitten: Boolean,
    ): Int {
        val min = if (isKitten) 96 else 48
        val tuned =
            when {
                // If model is slower than realtime, increase chunk size for throughput.
                avgRtf > 1.20f -> current + 20

                avgRtf > 0.95f -> current + 10

                avgRtf < 0.55f -> current - 10

                avgRtf < 0.75f -> current - 6

                else -> current
            }
        return tuned.coerceIn(min, max)
    }
}
