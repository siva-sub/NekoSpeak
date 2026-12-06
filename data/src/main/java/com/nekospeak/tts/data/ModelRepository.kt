package com.nekospeak.tts.data

import android.content.Context
import android.util.Log
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

data class ModelFile(
    val fileName: String,
    val downloadUrl: String,
    val description: String,
)

data class ModelInfo(
    val id: String,
    val name: String,
    val description: String,
    val files: List<ModelFile>,
    val version: String = "1.0",
    val isSpeechEngine: Boolean = true,
)

/** Bytes refer to the current file, not the entire multi-file model. */
data class ModelFileProgress(
    val fileName: String,
    val fileNumber: Int,
    val fileCount: Int,
    val attempt: Int,
    val bytes: Long,
    val totalBytes: Long?,
)

object ModelRepository {
    private const val TAG = "ModelRepository"

    // Download hardening (#14): retry transient failures and resume from partial files.
    private const val MAX_DOWNLOAD_ATTEMPTS = 3
    private const val HTTP_PARTIAL_CONTENT = 206
    private const val HTTP_RANGE_NOT_SATISFIABLE = 416

    // URLs from KevinAHM's pocket-tts-onnx HF *model* repo (per-language bundles) and official tts-voices.
    // Fixes #24/#25: the old spaces/KevinAHM/pocket-tts-web Space no longer serves the model files,
    // and the models moved into a per-language bundle layout with INT8 variants of every session.
    // See PR #27 (guan-tends) — URLs verified live before adoption.
    private const val HF_BASE = "https://huggingface.co/KevinAHM/pocket-tts-onnx/resolve/58a6d00cf13d239b6748cb0769f35c580a8f606c"
    private const val POCKET_BUNDLE = "onnx/english_2026-04"
    private const val VOICES_BASE = "https://huggingface.co/kyutai/tts-voices/resolve/323332d33f997de8394f24a193e1a76df720e01a"

    // Keep the original private installation path so previously verified copies still work.
    const val PARADEE_DIRECTORY = "experimental/paradee"
    private val paradee = ModelInfo(
        id = SpeechModelIdentity.PARADEE_ENGLISH_ID,
        name = "Paradee 8M v1.3",
        description = "8.5 MB INT8 model · eight embedded presets · English (US/UK), French, Spanish and Hindi. 24 kHz audio.",
        version = "1.3",
        files = listOf("config.json", "onnx/paradee_int8.onnx").map { relative ->
            ModelFile("$PARADEE_DIRECTORY/$relative", "https://huggingface.co/sahilmahendrakar/Paradee-8M-v1.3/resolve/b569f5efb789af5ba643a44af348427242ceb784/$relative", relative)
        },
    )

    val models = if (DistributionModels.offlineOnly) listOf(paradee) else
        listOf(
            paradee,
            MultilingualPhonon.model,
            ModelInfo(PhononImport.ID, "Phonon 40M · English",
                "75.1 MB · ARM64 · English. By tapping Download you agree to comply with Gradium’s CC BY-NC 4.0 license (noncommercial use only; attribution required). Unmodified weights via the ldenoue mirror.",
                PhononImport.files.keys.map { ModelFile("phonon40/$it", "${PhononImport.MIRROR}/$it", it) }),
            ModelInfo("kitten2_mini_en", "KittenTTS 2 Mini · English",
                "INT4 · 53.2 MB · eleven English presets with the v2 style bank. Separate from Kitten Nano.",
                listOf("config.json", "vocab.json", "voices_en.npz", "kitten_tts_2_mini_int4.onnx").map {
                    ModelFile("kitten2/$it", "https://huggingface.co/KittenML/kitten-tts-2-mini/resolve/8e89ae2a718ee4bb893c67d67657e520e6112faf/$it", it)
                }, version = "2.0"),
            ModelInfo(
                id = "pocket_v1",
                name = "Pocket-TTS (Experimental)",
                description = "Required for voice cloning. English 2026-04 INT8 ONNX, encoder, decoder and presets (~151 MB). Six presets; noncommercial Jean/Cosette recordings are not automatically downloaded.",
                files =
                    listOf(
                        // ONNX models from the onnx/english_2026-04 bundle (all INT8 now)
                        ModelFile(
                            "${ModelArtifacts.POCKET_MODELS}/mimi_encoder_int8.onnx",
                            "$HF_BASE/$POCKET_BUNDLE/mimi_encoder_int8.onnx",
                            "Mimi Encoder INT8 (21MB)",
                        ),
                        ModelFile(
                            "${ModelArtifacts.POCKET_MODELS}/text_conditioner_int8.onnx",
                            "$HF_BASE/$POCKET_BUNDLE/text_conditioner_int8.onnx",
                            "Text Conditioner INT8 (16MB)",
                        ),
                        ModelFile(
                            "${ModelArtifacts.POCKET_MODELS}/flow_lm_main_int8.onnx",
                            "$HF_BASE/$POCKET_BUNDLE/flow_lm_main_int8.onnx",
                            "Flow LM Main INT8 (76MB)",
                        ),
                        ModelFile(
                            "${ModelArtifacts.POCKET_MODELS}/flow_lm_flow_int8.onnx",
                            "$HF_BASE/$POCKET_BUNDLE/flow_lm_flow_int8.onnx",
                            "Flow LM Flow INT8 (10MB)",
                        ),
                        ModelFile(
                            "${ModelArtifacts.POCKET_MODELS}/mimi_decoder_int8.onnx",
                            "$HF_BASE/$POCKET_BUNDLE/mimi_decoder_int8.onnx",
                            "Mimi Decoder INT8 (23MB)",
                        ),
                        // Tokenizer + voice BOS embedding (per bundle.json; engine-side prepend is PR #18 territory)
                        ModelFile("pocket/tokenizer.model", "$HF_BASE/$POCKET_BUNDLE/tokenizer.model", "Tokenizer (59KB)"),
                        ModelFile("pocket/bos_before_voice.npy", "$HF_BASE/$POCKET_BUNDLE/bos_before_voice.npy", "Voice BOS embedding"),
                        // Voice WAV files from official kyutai/tts-voices (encoded at runtime via mimi_encoder)
                        ModelFile("pocket/voices/alba.wav", "$VOICES_BASE/alba-mackenna/casual.wav", "Alba Voice"),
                        ModelFile("pocket/voices/marius.wav", "$VOICES_BASE/voice-donations/Selfie.wav", "Marius Voice"),
                        ModelFile("pocket/voices/javert.wav", "$VOICES_BASE/voice-donations/Butter.wav", "Javert Voice"),
                        ModelFile("pocket/voices/fantine.wav", "$VOICES_BASE/vctk/p244_023.wav", "Fantine Voice"),
                        ModelFile("pocket/voices/eponine.wav", "$VOICES_BASE/vctk/p262_023.wav", "Eponine Voice"),
                        ModelFile("pocket/voices/azelma.wav", "$VOICES_BASE/vctk/p303_023.wav", "Azelma Voice"),
                    ),
            ),
            ModelInfo(
                id = "kokoro_v1.0",
                name = "Kokoro v1.0",
                description = "High quality, expressive standard voices.",
                files =
                    listOf(
                        ModelFile(
                            ModelArtifacts.KOKORO_MODEL,
                            "https://github.com/siva-sub/NekoSpeak/releases/download/v1.0.0/kokoro-v1.0.int8.onnx",
                            "Model Weights",
                        ),
                        ModelFile(
                            ModelArtifacts.KOKORO_VOICES,
                            "https://github.com/siva-sub/NekoSpeak/releases/download/v1.0.0/voices-v1.0.bin",
                            "Voice Pack",
                        ),
                    ),
            ),
            ModelInfo("kitten2_nano_en", "KittenTTS 2 Nano · English",
                "22.6 MB · official INT8 English graph · ten preset voices, 24 kHz. Replaces v0.8; Mini is separate.",
                listOf("config.json", "vocab.json", "voices_en.npz", "kitten_tts_2_nano_en.onnx").map {
                    ModelFile("kitten2nano/$it", "https://huggingface.co/KittenML/kitten-tts-2-nano/resolve/0843ae614780b04e4260c91b601e374c4b81250d/$it", it)
                }, version = "2.0"),
            ModelInfo(
                id = "libtashkeel",
                isSpeechEngine = false,
                name = "Arabic vowel marks · Libtashkeel",
                description =
                    "Optional Arabic text preparation (~5 MB). Adds missing vowel marks before " +
                        "pronunciation. It is not an Arabic voice and cannot produce speech on its own.",
                files =
                    listOf(
                        ModelFile(
                            "arabic/libtashkeel.onnx",
                            "https://huggingface.co/TigreGotico/libtashkeel-diacritizer/resolve/main/libtashkeel.onnx",
                            "Libtashkeel ONNX model (MIT)",
                        ),
                    ),
            ),
            ModelInfo(
                id = "misaki_bart",
                isSpeechEngine = false,
                name = "English word pronunciation · Misaki BART",
                description =
                    "Optional US-English pronunciation for words outside Misaki's dictionary (~3 MB). " +
                        "Uses upstream BART; without it, unknown words use eSpeak mapped to Kokoro's phonemes. " +
                        "Not a speech engine. British English currently uses mapped eSpeak.",
                files =
                    listOf(
                        // US variant: pre-exported ONNX from konecth/graphemes_to_phonemes_en_us_onnx.
                        // These are ONNX exports of PeterReid's BART model — same config (grapheme_chars,
                        // phoneme_chars, 1-layer/1-head BART). No Python export step needed.
                        ModelFile(
                            "misaki_bart/en_us/encoder_model.onnx",
                            "https://huggingface.co/konecth/graphemes_to_phonemes_en_us_onnx/resolve/main/onnx/encoder_model.onnx",
                            "US BART encoder",
                        ),
                        ModelFile(
                            "misaki_bart/en_us/decoder_model.onnx",
                            "https://huggingface.co/konecth/graphemes_to_phonemes_en_us_onnx/resolve/main/onnx/decoder_model.onnx",
                            "US BART decoder",
                        ),
                        ModelFile(
                            "misaki_bart/en_us/config.json",
                            "https://huggingface.co/konecth/graphemes_to_phonemes_en_us_onnx/resolve/main/onnx/config.json",
                            "US BART config (grapheme/phoneme vocab)",
                        ),
                        // GB variant: no pre-exported ONNX exists. GB uses eSpeak fallback (always available).
                        // Export via scripts/export_bart_fallback_onnx.py if higher GB quality is needed.
                    ),
            ),
            ModelInfo(
                id = "supertonic", // Preserve existing user and Android voice preferences.
                name = "Supertonic 3",
                description = "31 languages · 10 multilingual presets (F1–F5, M1–M5) · 44.1 kHz. Official Supertone model, voices and config. About 401 MB; requires a 64-bit Android process. OpenRAIL license. Chinese and Tamil use other voices.",
                files = Supertonic3Catalog.files,
                version = "3",
            ),
        ) + IndicCatalog.models + MithiCatalog.models + ModelInfo("reverb_q8", "Reverb-TTS · Q8", "Software Mansion AI Labs · 16 presets, 7 languages · 875 MB · ARM64 Android 9+. Slow CPU synthesis; not recommended for continuous reading. Download for noncommercial use under CC BY-NC 4.0 and the Boson / Meta codec terms. Built with Higgs Materials licensed from Boson AI USA, Inc., Copyright Boson AI USA, Inc., All Rights Reserved and Meta Llama 3 licensed under the Meta Llama 3 Community License, Copyright Meta Platforms, Inc., All Right Reserved.", listOf(ModelFile("reverb_q8/reverb-tts-q8_0.gguf", "https://huggingface.co/JRufer/Reverb-TTS-GGUF/resolve/180f437fe7970f1cb2a5e09bea4c168ee67899e0/reverb-tts-q8_0.gguf", "reverb-tts-q8_0.gguf")))

    val speechModels = models.filter { it.isSpeechEngine }
    val languageComponents = models.filterNot { it.isSpeechEngine }

    private val _downloadStates = ConcurrentHashMap<String, MutableStateFlow<Float>>()
    private val downloadErrors = ConcurrentHashMap<String, String>()

    fun getDownloadProgress(modelId: String): StateFlow<Float>? = _downloadStates[modelId]?.asStateFlow()

    fun getDownloadError(modelId: String): String? = downloadErrors[modelId]

    // Hash pinned additions at transfer time; listing 188 voices must never rehash large files.
    private val fingerprints = mapOf(
        "kitten2nano/config.json" to (21108L to "165db76ea801f743b41ab922bdb50d0fcd40ea2b03db1dd0c9c3ce240cf73db7"),
        "kitten2nano/vocab.json" to (1313L to "f96ba7baac25095152c28d9d23bca33685cd7411aad802f9fb1c9a3d2b06d046"),
        "kitten2nano/voices_en.npz" to (5224846L to "8dd673489b0130f23dd32d8c8b7cd49cf454cad029eaa6f0cd8c0f386c374e3e"),
        "kitten2nano/kitten_tts_2_nano_en.onnx" to (17364795L to "3a63a18b3f5cb1dbd99d7f53cb60fdb995e23a21e98d21f9f32d378668dab98e"),
        "kitten2/config.json" to (18475L to "fb960637bf495a6cd363044ca4fb5d358cb7eba7fb3eb233c1914455f64e72fa"),
        "kitten2/vocab.json" to (1324L to "b007200ac2a7973ac25c509f8346815076b9d9f33758cb0bfe4de99e2f58f851"),
        "kitten2/voices_en.npz" to (5747328L to "5c18573d075f53f6f218c2056dfc84ad10e976e81e23d55e5a7a6adc6e9135a4"),
        "kitten2/kitten_tts_2_mini_int4.onnx" to (47468831L to "1b81e037d2381934d1c3d13dd63b5cbf7243cf78273d4135b5aa7288ff93d2a8"),
        "experimental/paradee/config.json" to (2103L to "021428dbdf35d2cc1d25f66e012ca2fef0439326eb3d60bea79955e223fdd713"),
        "experimental/paradee/onnx/paradee_int8.onnx" to (8462503L to "f68ed87562d040693dd0dd34e99c11b35ca24294e2149b840503bd1f25a2199f"),
    ) + MultilingualPhonon.fingerprints + PhononImport.files.mapKeys { "phonon40/${it.key}" } + IndicCatalog.fingerprints + MithiCatalog.hashes + ("reverb_q8/reverb-tts-q8_0.gguf" to (875481472L to "92edeef00d611151fccf6231e640f9029529d3058b447952ef0a3a58c8100b0e")) + Supertonic3Catalog.fingerprints
    /** Pinned transfer size when every file has a known length. */
    fun downloadBytes(id: String): Long? = models.firstOrNull { it.id == id }?.files?.sumOf { fingerprints[it.fileName]?.first ?: return null }

    private fun validArtifact(file: File, definition: ModelFile, verifyDigest: Boolean = false): Boolean {
        if (!isValidModelFile(file)) return false
        if(definition.fileName.startsWith("supertonic/v3/")){val part=Supertonic3Catalog.parts.firstOrNull{it.path==definition.fileName} ?: return false;return runCatching {Supertonic3Catalog.valid(part,file)}.getOrDefault(false)}
        val (size, expected) = fingerprints[definition.fileName] ?: return true
        if (file.length() != size) return false
        if (!verifyDigest) return true
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(65536); while (true) { val n = input.read(buf); if (n < 0) break; digest.update(buf,0,n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == expected
    }

    internal fun isValidModelFile(file: File): Boolean {
        if (!file.isFile || file.length() == 0L || file.name.endsWith(".part")) return false
        if (file.length() > 1024L) return true // Preserve existing binary-model installs.
        // Kitten's actual config is <1KB. Size alone cannot reject a JSON sidecar.
        return file.extension == "json" &&
            runCatching {
                file.bufferedReader().use { JsonParser.parseReader(it).isJsonObject }
            }.getOrDefault(false)
    }

    fun isBundled(modelId: String) = modelId == SpeechModelIdentity.PARADEE_ENGLISH_ID ||
        (!DistributionModels.offlineOnly && modelId == "mithi_tiny")

    fun isInstalled(
        context: Context,
        modelId: String,
    ): Boolean {
        if (DistributionModels.offlineOnly) {
            if (!DistributionModels.allows(modelId)) return false
            // Cheap discovery check; ParadeeEngine verifies both SHA-256 digests before use.
            return paradee.files.all { part ->
                val asset = "paradee/" + part.fileName.removePrefix("$PARADEE_DIRECTORY/")
                try { context.assets.open(asset).use { it.read() >= 0 } } catch (_: IOException) { false }
            }
        }
        if (isBundled(modelId)) return true
        val model = models.find { it.id == modelId } ?: return false
        return model.files.all { fileDef ->
            val file = ModelArtifacts(context.filesDir).resolve(fileDef.fileName)
            validArtifact(file, fileDef)
        }
    }

    suspend fun downloadModel(
        context: Context,
        modelId: String,
        onComplete: (Boolean) -> Unit,
    ) = downloadModel(context, modelId, {}, onComplete)

    suspend fun downloadModel(
        context: Context,
        modelId: String,
        onFileProgress: (ModelFileProgress) -> Unit,
        onComplete: (Boolean) -> Unit,
    ) = withContext(Dispatchers.IO) {
        if (DistributionModels.offlineOnly) {
            val ready = isInstalled(context, modelId)
            if (!ready) downloadErrors[modelId] = "This offline edition only uses the Paradee files included in the app."
            withContext(Dispatchers.Main) { onComplete(ready) }
            return@withContext
        }
        val model = models.find { it.id == modelId }
        if(!PhononTerms.allowed(context,modelId)){downloadErrors[modelId]="Review the Phonon model terms in Downloads before continuing.";withContext(Dispatchers.Main){onComplete(false)};return@withContext}
        if (isBundled(modelId)) {
            withContext(Dispatchers.Main) { onComplete(true) }; return@withContext
        }
        if(modelId=="supertonic" && !android.os.Process.is64Bit()){downloadErrors[modelId]="The official Supertonic 3 graphs require a 64-bit Android build.";withContext(Dispatchers.Main){onComplete(false)};return@withContext}
        if (modelId == "reverb_q8" && (android.os.Build.VERSION.SDK_INT < 28 || !java.io.File(context.applicationInfo.nativeLibraryDir, "libreverb_render.so").canExecute())) {
            downloadErrors[modelId] = "Reverb Q8 requires the ARM64 build on Android 9 or later."
            withContext(Dispatchers.Main) { onComplete(false) }; return@withContext
        }
        if (modelId == PhononImport.ID && !PhononImport.supported(context)) {
            downloadErrors[modelId] = "Phonon requires ARM64."
            withContext(Dispatchers.Main) { onComplete(false) }; return@withContext
        }
        if (model == null) {
            downloadErrors[modelId] = "Unknown model: $modelId"
            withContext(Dispatchers.Main) { onComplete(false) }
            return@withContext
        }
        val progressFlow = MutableStateFlow(0f)
        if (_downloadStates.putIfAbsent(modelId, progressFlow) != null) {
            withContext(Dispatchers.Main) { onComplete(false) }
            return@withContext
        }
        downloadErrors.remove(modelId)
        val downloadContext = currentCoroutineContext()

        try {
            val totalFiles = model.files.size
            var filesDownloaded = 0

            for (fileDef in model.files) {
                val targetFile = ModelArtifacts(context.filesDir).resolve(fileDef.fileName)

                // Skip if already downloaded and valid
                downloadContext.ensureActive()
                if (validArtifact(targetFile, fileDef, verifyDigest = true)) {
                    Log.d(TAG, "File already exists: ${fileDef.fileName}")
                    filesDownloaded++
                    progressFlow.value = filesDownloaded.toFloat() / totalFiles
                    continue
                }

                // Create parent directories
                targetFile.parentFile?.mkdirs()

                Log.i(TAG, "Downloading: ${fileDef.downloadUrl}")

                var lastUpdate = 0L
                var lastAttempt = 0
                var lastTotal: Long? = null
                downloadFile(fileDef.downloadUrl, targetFile) { attempt, bytes, total ->
                    downloadContext.ensureActive()
                    val now = System.nanoTime()
                    // Check cancellation on every buffer, but do not redraw the UI for every 8 KiB.
                    if (attempt != lastAttempt || total != lastTotal || bytes == total || now - lastUpdate >= 100_000_000L) {
                        val fraction = total?.let { (bytes.toFloat() / it).coerceIn(0f, 1f) } ?: 0f
                        // Reserve completion for a validated install, not the final network byte.
                        progressFlow.value = ((filesDownloaded + fraction) / totalFiles).coerceAtMost(.999f)
                        val update = ModelFileProgress(targetFile.name, filesDownloaded + 1, totalFiles, attempt, bytes, total)
                        withContext(Dispatchers.Main) { onFileProgress(update) }
                        lastUpdate = now
                        lastAttempt = attempt
                        lastTotal = total
                    }
                }
                if (!validArtifact(targetFile, fileDef, verifyDigest = true)) {
                    targetFile.delete()
                    throw IOException("Invalid downloaded file: ${fileDef.fileName}")
                }

                filesDownloaded++
                Log.i(TAG, "Downloaded: ${fileDef.fileName} (${targetFile.length() / 1024}KB)")
            }

            progressFlow.value = 1f
            if(modelId=="supertonic")Supertonic3Catalog.retireMobileGraphs(ModelArtifacts(context.filesDir))
            Log.i(TAG, "Model $modelId download complete")
            withContext(Dispatchers.Main) { onComplete(true) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            downloadErrors[modelId] = e.message ?: "Download failed (${e.javaClass.simpleName})"
            Log.e(TAG, "Download failed for $modelId", e)
            withContext(Dispatchers.Main) { onComplete(false) }
        } finally {
            _downloadStates.remove(modelId)
        }
    }

    /**
     * Download a single file with retry and resume support.
     *
     * Hardened for flaky mobile networks (#14):
     *   - Up to [MAX_DOWNLOAD_ATTEMPTS] attempts per file.
     *   - HTTP Range resume from the existing partial file so a dropped connection
     *     does not restart a 200MB download from zero.
     *   - Final size validated against Content-Length when the server reports it; a
     *     truncated file is treated as a failure and retried.
     *   - Bytes remain in a .part file between attempts and user retries. Only a
     *     complete nonempty response is promoted to the installed filename.
     */
    internal suspend fun downloadFile(
        urlString: String,
        targetFile: File,
        onProgress: suspend (Int, Long, Long?) -> Unit,
    ) {
        val partial = File(targetFile.path + ".part")
        var lastError: Exception? = null
        repeat(MAX_DOWNLOAD_ATTEMPTS) { attempt ->
            try {
                downloadFileOnce(urlString, partial) { bytes, total -> onProgress(attempt + 1, bytes, total) }
                if (!partial.renameTo(targetFile)) throw IOException("Cannot finalize ${targetFile.name}; check free storage")
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "Download attempt ${attempt + 1}/$MAX_DOWNLOAD_ATTEMPTS failed for ${targetFile.name}: ${e.message}")
            }
        }
        throw IOException("${targetFile.name}: ${lastError?.message ?: "download failed"}", lastError)
    }

    private suspend fun downloadFileOnce(
        urlString: String,
        targetFile: File,
        onProgress: suspend (Long, Long?) -> Unit,
    ) {
        var connection: HttpURLConnection? = null
        try {
            var currentUrl = urlString
            var redirectCount = 0
            val maxRedirects = 5

            // Resume offset: if a partial file exists, continue from where we left off.
            val existingBytes = if (targetFile.exists()) targetFile.length() else 0L
            // Handle redirects manually (HuggingFace uses both relative and absolute URLs).
            while (redirectCount < maxRedirects) {
                onProgress(existingBytes, null)
                val url = URL(currentUrl)
                connection = url.openConnection() as HttpURLConnection
                connection.connectTimeout = 30000
                connection.readTimeout = 120000 // 2 min timeout for large files
                connection.requestMethod = "GET"
                connection.setRequestProperty("User-Agent", "NekoSpeak-TTS/1.0")
                connection.setRequestProperty("Accept-Encoding", "identity")
                connection.instanceFollowRedirects = false // Handle redirects manually
                // Request resume if we have a partial file. Both GitHub Releases and
                // HuggingFace LFS honor Range requests.
                if (existingBytes > 0L) {
                    connection.setRequestProperty("Range", "bytes=$existingBytes-")
                }

                val responseCode = connection.responseCode
                Log.d(TAG, "Response from ${url.host}: $responseCode")

                when (responseCode) {
                    HttpURLConnection.HTTP_OK -> {
                        break
                    }

                    // Full content from server
                    HTTP_PARTIAL_CONTENT -> {
                        break
                    }

                    // Resume honored (HTTP 206)
                    HttpURLConnection.HTTP_MOVED_TEMP, HttpURLConnection.HTTP_MOVED_PERM,
                    HttpURLConnection.HTTP_SEE_OTHER, 307, 308,
                    -> {
                        val location =
                            connection.getHeaderField("Location")
                                ?: throw IOException("Redirect without Location from ${url.host}")
                        val next = URL(url, location)
                        if (next.protocol !in setOf("http", "https") || (url.protocol == "https" && next.protocol != "https")) {
                            throw IOException("Unsafe redirect from ${url.host}")
                        }
                        currentUrl = next.toExternalForm()
                        connection.disconnect()
                        connection = null
                        redirectCount++
                    }

                    // 416 Range Not Satisfiable means our partial is already complete
                    // or the server can't honor the range. Fall back to a full download.
                    HTTP_RANGE_NOT_SATISFIABLE -> {
                        Log.w(TAG, "Server rejected range for ${targetFile.name}, restarting from zero")
                        runCatching { targetFile.delete() }
                        throw IOException("Server rejected range (HTTP 416); retrying from zero")
                    }

                    else -> {
                        throw IOException("HTTP $responseCode from ${url.host}")
                    }
                }
            }

            if (redirectCount >= maxRedirects) {
                throw IOException("Too many redirects")
            }

            val conn = connection!!
            val resumed = conn.responseCode == HTTP_PARTIAL_CONTENT
            val reportedLength = conn.contentLengthLong
            val totalSize =
                if (resumed) {
                    val range =
                        Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(conn.getHeaderField("Content-Range") ?: "")
                            ?: throw IOException("Missing or invalid Content-Range")
                    val (start, end, total) = range.destructured.toList().map { it.toLong() }
                    if (start != existingBytes || end < start || total <= end ||
                        (reportedLength >= 0 && reportedLength != end - start + 1)
                    ) {
                        throw IOException("Invalid resume range for ${targetFile.name}")
                    }
                    total
                } else {
                    reportedLength // 200 means Range was ignored; restart instead of appending.
                }
            if (conn.contentType?.substringBefore(';')?.trim() == "text/html") {
                throw IOException("Server returned HTML instead of a model file")
            }
            Log.d(TAG, "Content length: $reportedLength bytes (resumed=$resumed, total=$totalSize)")

            val bytesAlready = if (resumed) existingBytes else 0L
            var bytesDownloaded = bytesAlready
            val append = resumed

            connection.inputStream.use { input ->
                FileOutputStream(targetFile, append).use { output ->
                    val buffer = ByteArray(8192)
                    var bytesRead: Int

                    val knownTotal = totalSize.takeIf { it > 0 }
                    onProgress(bytesDownloaded, knownTotal)
                    while (true) {
                        bytesRead = input.read(buffer)
                        if (bytesRead == -1) break
                        output.write(buffer, 0, bytesRead)
                        bytesDownloaded += bytesRead

                        onProgress(bytesDownloaded, knownTotal)
                    }
                }
            }

            // Validate final size if the server told us the total. A clean stream end
            // does not guarantee completeness (e.g. server closed early), so verify.
            if (targetFile.length() == 0L || (totalSize >= 0 && targetFile.length() != totalSize)) {
                if (totalSize >= 0 && targetFile.length() > totalSize) targetFile.delete()
                throw IOException("Incomplete download: ${targetFile.name} (expected $totalSize bytes)")
            }
            Log.i(TAG, "Downloaded ${targetFile.length() / 1024}KB to ${targetFile.name}")
        } finally {
            connection?.disconnect()
        }
    }

    fun deleteModel(
        context: Context,
        modelId: String,
    ) {
        if (isBundled(modelId)) return
        val model = models.find { it.id == modelId } ?: return
        model.files.forEach { fileDef ->
            val file = ModelArtifacts(context.filesDir).resolve(fileDef.fileName)
            if (file.exists()) file.delete()
            File(file.path + ".part").delete()
        }
    }
}
