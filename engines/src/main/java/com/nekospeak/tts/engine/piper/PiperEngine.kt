package com.nekospeak.tts.engine.piper

import com.nekospeak.tts.engine.OnnxRuntimeManager
import com.nekospeak.tts.engine.OnnxSessions

import com.nekospeak.tts.data.EngineSettings
import com.nekospeak.tts.data.engineSettings

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.nekospeak.tts.engine.DevicePerformanceProfile
import com.nekospeak.tts.engine.EspeakWrapper
import com.nekospeak.tts.engine.SentenceBuffer
import com.nekospeak.tts.engine.SynthesisRequest
import com.nekospeak.tts.engine.TtsAudioSink
import com.nekospeak.tts.engine.TtsEngine
import com.nekospeak.tts.engine.misaki.G2P
import com.nekospeak.tts.engine.misaki.Lexicon
import com.nekospeak.tts.engine.misaki.OutputMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

class PiperEngine(
    private val context: Context,
    private val voiceId: String,
    private val prefs: EngineSettings = engineSettings(context),
    private val sessions: OnnxSessions = OnnxRuntimeManager,
) : TtsEngine {
    companion object {
        private const val TAG = "PiperEngine"
        private const val PAD = "_"
        private const val BOS = "^"
        private const val EOS = "$"
    }

    private var config: PiperConfig? = null
    private var espeak: EspeakWrapper? = null
    private var misakiG2P: G2P? = null
    private var misakiLexicon: Lexicon? = null
    // Separate readers can share a graph without closing each other’s live session.
    private var lease: com.nekospeak.tts.engine.SessionLease? = null
    private var initialized = false

    @Volatile private var stopFlag = false

    /**
     * V2 contract entry point. Delegates to the streaming per-sentence pipeline below,
     * which feeds audio through the sink as each sentence completes.
     */
    override suspend fun synthesize(
        request: SynthesisRequest,
        sink: TtsAudioSink,
    ) {
        synthesizeSentences(
            text = request.text,
            speed = request.speed,
            voice = request.voice,
            sink = sink,
        )
    }

    private val punctuationNormalizationMap =
        mapOf(
            '。' to '.',
            '．' to '.',
            '，' to ',',
            '、' to ',',
            '！' to '!',
            '？' to '?',
            '：' to ':',
            '；' to ';',
            '（' to '(',
            '）' to ')',
            '【' to '[',
            '】' to ']',
        )

    override suspend fun initialize(): Boolean =
        withContext(Dispatchers.IO) {
            try {
                Log.i(TAG, "PiperEngine: initializing voice $voiceId")

                val repo =
                    com.nekospeak.tts.data
                        .VoiceRepository(context)
                val files = repo.getLocalPath(voiceId)

                if (files == null) {
                    Log.e(TAG, "Voice files not found for $voiceId")
                    return@withContext false
                }

                val (modelFile, jsonFile) = files
                Log.v(TAG, "STEP 1: Files resolved. Model=${modelFile.absolutePath}, JSON=${jsonFile.absolutePath}")

                // Extraction Logic for Bundled Voice (Amy)
                if (voiceId == "en_US-amy-low") {
                    if (!modelFile.exists()) {
                        Log.i(TAG, "Extracting bundled model $voiceId... (Asset Open)")
                        try {
                            context.assets.open("piper/$voiceId.onnx").use { input ->
                                modelFile.outputStream().use { output -> input.copyTo(output) }
                            }
                            Log.v(TAG, "Model extracted.")
                            context.assets.open("piper/$voiceId.onnx.json").use { input ->
                                jsonFile.outputStream().use { output -> input.copyTo(output) }
                            }
                            Log.v(TAG, "JSON extracted.")
                        } catch (e: Exception) {
                            Log.e(TAG, "Asset extraction failed!", e)
                            return@withContext false
                        }
                    }
                } else {
                    if (!modelFile.exists() || !jsonFile.exists()) {
                        Log.e(TAG, "Model files missing for $voiceId at ${modelFile.absolutePath}")
                        return@withContext false
                    }
                }
                Log.v(TAG, "STEP 2: Assets verified.")

                val jsonString = jsonFile.readText()
                Log.v(TAG, "STEP 3: JSON read (${jsonString.length} chars). Parsing Gson...")
                config = Gson().fromJson(jsonString, PiperConfig::class.java)
                if (config == null) {
                    Log.e(TAG, "Gson returned null config!")
                    return@withContext false
                }
                Log.v(TAG, "STEP 4: Config loaded. SampleRate=${config?.audio?.sampleRate}")

                // 2. Init ONNX
                Log.v(TAG, "STEP 5: Initializing ONNX Environment...")
                try {
                    // Use the user-configured thread count (default 6) like Kokoro/Pocket engines.
                    // Previously this was hardcoded to 1 thread, which saturated a single core and
                    // caused the UI lag / jerky scrolling reported in #11 part 2.
                    // Fixes: https://github.com/siva-sub/NekoSpeak/issues/11 (Piper lag)
                    val threads = prefs.cpuThreads
                    val acquired = sessions.acquire(modelFile, threads)
                    lease?.close()
                    lease = acquired
                    Log.v(TAG, "ONNX Session created via OnnxRuntimeManager (threads=$threads).")
                } catch (e: Throwable) {
                    Log.e(TAG, "CRITICAL: ONNX Init Failed!", e)
                    throw e
                }
                Log.v(TAG, "STEP 6: ONNX Ready.")

                // 3. Init Espeak
                Log.v(TAG, "STEP 7: Checking Espeak Data...")
                val dataDir = java.io.File(context.filesDir, "espeak-ng-data")
                if (!dataDir.exists()) {
                    Log.v(TAG, "Extracting espeak-ng-data...")
                    com.nekospeak.tts.utils.AssetUtils
                        .extractAssets(context, "espeak-ng-data", context.filesDir)
                }
                Log.v(TAG, "Initializing EspeakWrapper JNI...")
                espeak = EspeakWrapper()
                val res = espeak?.initializeSafe(context.filesDir.absolutePath)
                if (res == -1) {
                    Log.e(TAG, "Espeak init failed (JNI returned -1)")
                    return@withContext false
                }
                Log.v(TAG, "STEP 8: Espeak Ready.")

                // 4. Init Misaki G2P (for English voices only)
                val espeakVoice = config?.espeak?.voice ?: "en-us"
                Log.v(TAG, "STEP 9: Init Misaki (Voice=$espeakVoice)...")
                if (espeakVoice.startsWith("en")) {
                    try {
                        val isBritish = espeakVoice.contains("gb")
                        misakiLexicon = Lexicon(com.nekospeak.tts.engine.misaki.AndroidG2pResources(context), isBritish)
                        misakiLexicon?.load()

                        // Create G2P with eSpeak fallback
                        misakiG2P =
                            G2P(misakiLexicon!!, fallback = { word: String ->
                                // Fallback: use eSpeak for unknown words
                                espeak?.textToPhonemesSafe(word, espeakVoice) ?: ""
                            })
                        Log.i(TAG, "Misaki G2P initialized (british=$isBritish)")
                    } catch (e: Exception) {
                        Log.w(TAG, "Misaki init failed, using eSpeak only", e)
                        misakiG2P = null
                    }
                }

                initialized = true
                Log.i(TAG, "PiperEngine initialized successfully.")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize PiperEngine", e)
                false
            }
        }

    @Suppress("UNUSED_PARAMETER")
    private suspend fun synthesizeSentences(
        text: String,
        speed: Float, // Used as length_scale inverse
        voice: String?,
        sink: TtsAudioSink,
    ) {
        withContext(Dispatchers.Default) {
            // Reset stop flag at start of new generation
            stopFlag = false

            if (!initialized) throw IllegalStateException("Not initialized")
            val session =
                lease?.session
                    ?: throw IllegalStateException("ONNX session not available")
            val env =
                sessions
                    .getEnvironment()
            val conf = config!!

            // Split text into sentences and infer each one independently.
            // This is critical for real-time ebook reading: without splitting, Piper does ONE
            // session.run() for the entire input, so a 1000-char paragraph produces 3-8s
            // of silence before the first sound. With sentence splitting, the first sentence's
            // audio reaches the speaker in ~200-400ms.
            // Adaptive sentence splitting: use device profile to set max chars per inference.
            // Shorter chunks on slow devices = faster first audio; longer on fast devices = better throughput.
            val perfProfile = DevicePerformanceProfile.getInstance()
            perfProfile.probeIfCold()
            val sentenceBuffer =
                SentenceBuffer(
                    minChars = 10,
                    maxChars = perfProfile.recommendedPiperMaxChars,
                    onSentence = {},
                )
            val sentences = sentenceBuffer.split(text)
            Log.d(TAG, "Split input into ${sentences.size} sentence chunks for streaming")

            var charCursor = 0 // Track position in original text for rangeStart highlighting
            for (sentence in sentences) {
                if (stopFlag) break
                if (sentence.isBlank()) {
                    charCursor += sentence.length + 1 // +1 for the delimiter that was consumed
                    continue
                }

                val sentenceStart = charCursor
                val sentenceEnd = (charCursor + sentence.length).coerceAtMost(text.length)

                val normalizedText = normalizePunctuationForPhonemizer(sentence)

                // 1. Phonemize
                val rawPhonemes = espeak?.textToPhonemesSafe(normalizedText, conf.espeak.voice) ?: ""

                // Debug Log
                Log.d(TAG, "Raw Phonemes: $rawPhonemes")

                // 2. Tokenize using greedy longest-match (NOT char-by-char)
                // This properly handles multi-character phonemes like "eɪ", "dʒ", "tʃ"
                val idMap = conf.phonemeIdMap
                val flattenedIds = mutableListOf<Long>()

                // Compute max key length for efficiency
                val maxKeyLen = idMap.keys.maxOfOrNull { it.length } ?: 1
                val keySet = idMap.keys

                // BOS (without blank separators yet)
                idMap[BOS]?.forEach { flattenedIds.add(it.toLong()) }

                // Greedy longest-match tokenization
                var i = 0
                var droppedCount = 0
                while (i < rawPhonemes.length) {
                    var matched = false
                    // Try lengths from maxKeyLen down to 1
                    for (len in minOf(maxKeyLen, rawPhonemes.length - i) downTo 1) {
                        val substr = rawPhonemes.substring(i, i + len)
                        if (keySet.contains(substr)) {
                            idMap[substr]?.forEach { flattenedIds.add(it.toLong()) }
                            i += len
                            matched = true
                            break // Exit the for loop on match
                        }
                    }
                    if (!matched) {
                        // Skip unknown symbol
                        droppedCount++
                        i++
                    }
                }

                if (droppedCount > 0) {
                    Log.w(TAG, "Dropped $droppedCount unknown phoneme symbols during tokenization")
                }

                idMap[EOS]?.forEach { flattenedIds.add(it.toLong()) }

                // Match Piper reference convention: intersperse blank token between all symbols,
                // including leading and trailing blanks.
                val padToken = idMap[PAD]?.firstOrNull()?.toLong() ?: 0L
                val tokenIds = mutableListOf<Long>()
                tokenIds.add(padToken)
                for (id in flattenedIds) {
                    tokenIds.add(id)
                    tokenIds.add(padToken)
                }

                if (flattenedIds.size <= 2) {
                    Log.e(
                        TAG,
                        "No valid phonemes generated for text: '$text'. Voice ($voiceId) likely does not support this language/script.",
                    )
                    return@withContext
                }

                // 3. Tensors
                val inputIds = tokenIds.toLongArray()
                val inputLengths = longArrayOf(inputIds.size.toLong())
                // Scales: [noise, length, noise_w]
                // length_scale: Lower = Faster. So we take config default / speed? Or just passed speed?
                // Let's assume passed 'speed' modifier multiplies the config default.
                // If config is 1.0 and we want 2x speed, length_scale should be 0.5.

                val baseLengthScale = conf.inference.lengthScale
                // Clamp speed to prevent divide by zero or extreme values
                val safeSpeed = speed.coerceIn(0.25f, 4.0f)
                val finalLengthScale = baseLengthScale / safeSpeed

                Log.i(
                    TAG,
                    "Generating with speed=$safeSpeed, baseScale=$baseLengthScale, finalScale=$finalLengthScale. Token Count: ${tokenIds.size}",
                )
                Log.d(TAG, "Token IDs: $tokenIds")

                val scales =
                    floatArrayOf(
                        conf.inference.noiseScale,
                        finalLengthScale,
                        conf.inference.noiseW,
                    )

                val inputTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(inputIds), longArrayOf(1, inputIds.size.toLong()))
                val lengthTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(inputLengths), longArrayOf(1))
                val scalesTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(scales), longArrayOf(3))

                val inputs =
                    mutableMapOf(
                        "input" to inputTensor,
                        "input_lengths" to lengthTensor,
                        "scales" to scalesTensor,
                    )
                // Multi-speaker Piper graphs require sid even for their first speaker.
                val sid = if ("sid" in session.inputNames) OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(0)), longArrayOf(1)) else null
                if (sid != null) inputs["sid"] = sid

                // 4. Run
                try {
                    // Check for stop request before expensive inference
                    if (stopFlag) {
                        return@withContext
                    }

                    val inferStart = System.currentTimeMillis()
                    val outputs = session.run(inputs)
                    val audioTensor = outputs[0] as OnnxTensor
                    val floatBuf = audioTensor.floatBuffer
                    val audio = FloatArray(floatBuf.remaining())
                    floatBuf.get(audio)
                    val inferMs = System.currentTimeMillis() - inferStart

                    // Record RTF for device-adaptive profiling (shared across all engines).
                    val audioMs = (audio.size.toFloat() / (config?.audio?.sampleRate ?: 22050) * 1000).toLong()
                    if (audioMs > 0) {
                        DevicePerformanceProfile.getInstance().recordRtf(inferMs, audioMs)
                    }

                    // Check for stop request before callback
                    if (!stopFlag) {
                        // Report text range for ebook reader highlighting.
                        sink.reportRange(sentenceStart, sentenceEnd)
                        val proceed = sink.onAudioAvailable(audio)
                        if (!proceed) {
                            stopFlag = true
                        }
                    }

                    charCursor = sentenceEnd + 1

                    audioTensor.close() // Close extracted tensor
                    outputs.close()
                } catch (e: Exception) {
                    Log.e(TAG, "Inference failed", e)
                    throw e
                } finally {
                    inputTensor.close()
                    lengthTensor.close()
                    scalesTensor.close()
                    sid?.close()
                }
            } // end for (sentence in sentences)
        }
    }

    private fun normalizePunctuationForPhonemizer(input: String): String {
        if (input.isEmpty()) return input
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(punctuationNormalizationMap[ch] ?: ch)
        }
        return sb.toString()
    }

    override fun getSampleRate(): Int = config?.audio?.sampleRate ?: 22050

    override fun getVoices(): List<String> = listOf(voiceId) // Return actual voice ID

    override fun isInitialized(): Boolean = initialized

    override fun stop() {
        stopFlag = true
        Log.d(TAG, "Stop requested")
    }

    override fun release() {
        lease?.close()
        lease = null
        initialized = false
    }
}
