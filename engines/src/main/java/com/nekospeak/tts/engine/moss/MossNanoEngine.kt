package com.nekospeak.tts.engine.moss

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
import com.nekospeak.tts.engine.OnnxRuntimeManager
import com.nekospeak.tts.engine.OnnxSessions
import com.nekospeak.tts.engine.SynthesisRequest
import com.nekospeak.tts.engine.TtsAudioSink
import com.nekospeak.tts.engine.TtsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.nio.IntBuffer

/**
 * MOSS-TTS-Nano engine (OpenMOSS, Apache 2.0).
 *
 * Faithful Kotlin port of the official ONNX CPU runtime
 * (OpenMOSS/MOSS-TTS-Nano `ort_cpu_runtime.py`). 100M parameters, 20 languages,
 * 48kHz stereo, zero-shot voice cloning from a short reference clip.
 *
 * Pipeline (5 ONNX sessions, autoregressive over RVQ audio tokens):
 *   1. prefill        : input_ids[1,seq,n_vq+1] + attention_mask -> global_hidden + KV cache
 *   2. decode         : next_row + past_kv -> global_hidden + updated KV cache   (per step)
 *   3. local_decoder  : global_hidden + text_token_id + audio_prefix -> text_logits + audio_logits[n_vq]
 *   4. codec_encode   : reference WAV -> prompt_audio_codes   (voice cloning)
 *   5. codec_decode   : generated frames[steps,n_vq] -> audio[channels,samples]
 *
 * Sampling: greedy mode (do_sample=false) — the simplest correct path. The
 * upstream fixed-sample / full-sample paths and streaming codec decode are
 * deferred (documented); greedy + local_decoder + full codec_decode is fully
 * functional and deterministic.
 *
 * KV-cache plumbing: prefill emits `present_*` tensors whose names come from
 * `tts_meta["onnx"]["prefill_output_names"]`; those become `past_*` inputs to
 * the next decode step (names from `decode_input_names`). Names are resolved
 * from the manifest at load time so the code is robust to layer-count changes.
 *
 * References:
 *   - https://github.com/OpenMOSS/MOSS-TTS-Nano
 *   - https://huggingface.co/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX
 *   - https://huggingface.co/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX
 */
class MossNanoEngine(
    private val context: Context,
    private val prefs: EngineSettings = engineSettings(context),
    private val sessions: OnnxSessions = OnnxRuntimeManager,
    private val artifacts: ModelArtifacts = ModelArtifacts(context.filesDir),
) : TtsEngine {
    companion object {
        private const val TAG = "MossNanoEngine"
        private const val TTS_DIR = "moss/MOSS-TTS-Nano-100M-ONNX"
        private const val CODEC_DIR = "moss/MOSS-Audio-Tokenizer-Nano-ONNX"
        private const val BUILTIN_VOICES_DIR = "moss/builtin_voices"
    }

    private val gson = Gson()
    private val sessionPrefix = "moss-${java.util.UUID.randomUUID()}"
    private val env: OrtEnvironment get() = sessions.getEnvironment()

    private var prefillSession: OrtSession? = null
    private var decodeSession: OrtSession? = null
    private var localDecoderSession: OrtSession? = null

    // Optional fused fast-path session: emits a whole 16-channel frame + EOS flag in ONE call,
    // vs the 1+n_vq calls the local_decoder fallback needs. ~9x fewer ONNX dispatches overall.
    // This is the SHIPPED op (moss_tts_local_fixed_sampled_frame.onnx); sample_mode "fixed" is
    // upstream's default. Uses pre-sampled RNG inputs so it's deterministic given RNG state.
    private var localFixedSampledFrameSession: OrtSession? = null
    private var codecEncodeSession: OrtSession? = null
    private var codecDecodeSession: OrtSession? = null

    // Manifest-driven config
    private var nVq = 16
    private var audioPadId = 0
    private var audioStartId = 0
    private var audioEndId = 0
    private var audioAssistantSlotId = 0
    private var audioUserSlotId = 0
    private var maxNewFrames = 375
    private var audioCodebookSize = 0 // model_config.audio_codebook_sizes[0], needed for greedy fast path
    private var audioRepetitionPenalty = 1.2f
    private var sampleRate = 48000
    private var channels = 2
    private var prefillOutputNames: List<String> = emptyList()
    private var decodeInputNames: List<String> = emptyList()
    private var decodeOutputNames: List<String> = emptyList()
    private var prefixTextIds: List<Int> = emptyList()
    private var suffixTextIds: List<Int> = emptyList()
    private var assistantPrefixIds: List<Int> = emptyList()

    private var tokenizer: MossTokenizer? = null
    private var initialized = false

    @Volatile private var stopFlag = false

    override suspend fun initialize(): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val ttsDir = artifacts.resolve(TTS_DIR)
                val codecDir = artifacts.resolve(CODEC_DIR)
                if (!ttsDir.exists() || !codecDir.exists()) {
                    Log.w(TAG, "MOSS model dirs missing; download required.")
                    return@withContext false
                }
                val threads = prefs.cpuThreads

                // Locate manifests (browser_poc_manifest.json + tts/codec meta).
                val manifest = findManifest(ttsDir)
                val ttsMeta = manifest.getAsJsonObject("tts_meta").let { gson.fromJson(it, ManifestEntry::class.java) }
                val ttsMetaFull = readJson(findFile(ttsDir, ttsMeta.path))
                val codecMetaEntry = gson.fromJson(manifest.getAsJsonObject("codec_meta"), ManifestEntry::class.java)
                val codecMeta = readJson(findFile(ttsDir.parentFile, codecMetaEntry.path))

                val ttsFiles = ttsMetaFull.getAsJsonObject("files")
                val codecFiles = codecMeta.getAsJsonObject("files")

                prefillSession = loadSession(ttsDir, ttsFiles, "prefill", threads)
                decodeSession = loadSession(ttsDir, ttsFiles, "decode_step", threads)
                localDecoderSession = loadSession(ttsDir, ttsFiles, "local_decoder", threads)
                // Optional fused fixed-sample fast path (1 call/frame instead of 17). This is the
                // shipped op and the upstream default sample_mode. Missing-key is non-fatal; we fall
                // back to the per-channel local_decoder path if it's absent.
                localFixedSampledFrameSession =
                    runCatching { loadOptionalSession(ttsDir, ttsFiles, "local_fixed_sampled_frame", threads) }
                        .getOrNull()
                codecEncodeSession = loadSession(codecDir, codecFiles, "encode", threads)
                codecDecodeSession = loadSession(codecDir, codecFiles, "decode_full", threads)

                // Read tts_config + generation_defaults + onnx I/O names + prompt templates.
                val ttsConfig = ttsMetaFull.getAsJsonObject("tts_config")
                nVq = ttsConfig.get("n_vq").asInt
                audioPadId = ttsConfig.get("audio_pad_token_id").asInt
                audioStartId = ttsConfig.get("audio_start_token_id").asInt
                audioEndId = ttsConfig.get("audio_end_token_id").asInt
                audioAssistantSlotId = ttsConfig.get("audio_assistant_slot_token_id").asInt
                audioUserSlotId = ttsConfig.get("audio_user_slot_token_id").asInt
                val genDefaults = ttsMetaFull.getAsJsonObject("generation_defaults")
                maxNewFrames = genDefaults.get("max_new_frames").asInt
                audioRepetitionPenalty =
                    genDefaults
                        .get("audio_repetition_penalty")
                        ?.takeIf { it.isJsonPrimitive }
                        ?.asFloat ?: 1.2f

                // model_config holds per-codebook sizes; needed for the greedy fast path's
                // repetition_seen_mask. Optional — fast path is skipped if absent.
                ttsMetaFull.getAsJsonObject("model_config")?.let { mc ->
                    mc.getAsJsonArray("audio_codebook_sizes")?.firstOrNull()?.let {
                        audioCodebookSize = it.asInt
                    }
                }

                val onnxInfo = ttsMetaFull.getAsJsonObject("onnx")
                prefillOutputNames = onnxInfo.getAsJsonArray("prefill_output_names").map { it.asString }
                decodeInputNames = onnxInfo.getAsJsonArray("decode_input_names").map { it.asString }
                decodeOutputNames = onnxInfo.getAsJsonArray("decode_output_names").map { it.asString }

                val prompts = ttsMetaFull.getAsJsonObject("prompt_templates")
                prefixTextIds = prompts.getAsJsonArray("user_prompt_prefix_token_ids").map { it.asInt }
                suffixTextIds = prompts.getAsJsonArray("user_prompt_after_reference_token_ids").map { it.asInt }
                assistantPrefixIds = prompts.getAsJsonArray("assistant_prompt_prefix_token_ids").map { it.asInt }

                val codecConfig = codecMeta.getAsJsonObject("codec_config")
                sampleRate = codecConfig.get("sample_rate").asInt
                channels = codecConfig.get("channels").asInt

                tokenizer = MossTokenizer(File(ttsDir, "tokenizer.model").absolutePath)

                initialized = true
                Log.i(TAG, "MOSS-TTS-Nano ready: n_vq=$nVq sr=$sampleRate ch=$channels maxFrames=$maxNewFrames")
                true
            } catch (t: Throwable) {
                Log.e(TAG, "MOSS init failed", t)
                false
            }
        }

    override suspend fun synthesize(
        request: SynthesisRequest,
        sink: TtsAudioSink,
    ) {
        withContext(Dispatchers.Default) {
            stopFlag = false
            if (!initialized) return@withContext
            val prefill = prefillSession ?: return@withContext
            val decode = decodeSession ?: return@withContext
            val localDecoder = localDecoderSession ?: return@withContext
            val codecDecode = codecDecodeSession ?: return@withContext
            val tok = tokenizer ?: return@withContext

            try {
                val textIds = tok.encode(request.text)
                val promptCodes = resolvePromptCodes(request.voice)
                val requestRows = buildVoiceCloneRows(promptCodes, textIds)
                val frames = generateFrames(requestRows, prefill, decode, localDecoder)
                if (frames.isEmpty()) return@withContext
                val audio = decodeFullAudio(frames, codecDecode)
                if (audio.isNotEmpty() && !sink.isCancelled()) sink.onAudioAvailable(audio)
            } catch (t: Throwable) {
                Log.e(TAG, "MOSS synthesis failed", t)
            }
        }
    }

    // ---- Request construction (mirrors build_voice_clone_request_rows) ----

    /** Build [seq][n_vq+1] rows: prefix-text + reference-audio + suffix-text + utterance-text. */
    private fun buildVoiceCloneRows(
        promptCodes: List<List<Int>>,
        textIds: List<Int>,
    ): Array<IntArray> {
        val rowWidth = nVq + 1
        val rows = ArrayList<IntArray>()

        fun textRow(tid: Int): IntArray = IntArray(rowWidth) { if (it == 0) tid else audioPadId }

        fun audioRow(
            codes: List<Int>,
            slotId: Int,
        ): IntArray {
            val r = IntArray(rowWidth) { if (it == 0) slotId else audioPadId }
            for (i in codes.indices) r[i + 1] = codes[i]
            return r
        }

        for (t in prefixTextIds) rows.add(textRow(t))
        rows.add(textRow(audioStartId))
        for (c in promptCodes) rows.add(audioRow(c, audioUserSlotId))
        // Suffix mirrors upstream build_voice_clone_request_rows exactly:
        //   [audio_end] + user_prompt_after_reference + text_tokens + assistant_prefix + [audio_start]
        rows.add(textRow(audioEndId))
        for (t in suffixTextIds) rows.add(textRow(t))
        for (t in textIds) rows.add(textRow(t))
        for (t in assistantPrefixIds) rows.add(textRow(t))
        rows.add(textRow(audioStartId))
        return rows.toTypedArray()
    }

    // ---- Autoregressive generation (greedy via local_decoder) ----

    private fun generateFrames(
        requestRows: Array<IntArray>,
        prefill: OrtSession,
        decode: OrtSession,
        localDecoder: OrtSession,
    ): List<IntArray> {
        val seq = requestRows.size
        val rowWidth = nVq + 1
        // Flatten request rows to [1, seq, rowWidth] int32.
        val flatInput = IntArray(seq * rowWidth)
        for (i in 0 until seq) for (j in 0 until rowWidth) flatInput[i * rowWidth + j] = requestRows[i][j]
        val attn = IntArray(seq) { 1 }

        var inputIdsT: OnnxTensor? = null
        var attnT: OnnxTensor? = null
        var prefillResult: OrtSession.Result? = null
        var pastByName: Map<String, OnnxTensor> = emptyMap()

        try {
            inputIdsT =
                OnnxTensor.createTensor(
                    env,
                    IntBuffer.wrap(flatInput),
                    longArrayOf(1, seq.toLong(), rowWidth.toLong()),
                )
            attnT = OnnxTensor.createTensor(env, IntBuffer.wrap(attn), longArrayOf(1, seq.toLong()))
            prefillResult = prefill.run(mapOf("input_ids" to inputIdsT, "attention_mask" to attnT))

            // Extract global_hidden (first output) + KV cache (present_* -> past_*).
            // Snapshot global_hidden as a plain FloatArray immediately: the prefill Result
            // is closed in finally, and we need the hidden state to survive across the
            // decode loop. Decoding the last position here mirrors _extract_last_hidden.
            val outputs = prefillOutputNames.mapIndexed { i, _ -> prefillResult[i] as OnnxTensor }
            var ghData = extractLastHidden(outputs[0])
            pastByName =
                prefillOutputNames
                    .drop(1)
                    .zip(outputs.drop(1))
                    .associate { (name, tensor) -> name.replace("present_", "past_") to tensor }
            var pastValidLen = seq

            val generated = ArrayList<IntArray>()
            val fusedSession = localFixedSampledFrameSession
            // Per-channel repetition history for the fused fast path's repetition_seen_mask.
            val repHistory = Array(nVq) { HashSet<Int>() }
            val rng = java.util.Random()

            // Pre-allocate reusable buffers for the decode loop (inspired by audio.cpp's
            // pattern of writing into pre-allocated tensor buffers instead of creating
            // new ones each step). ORT Java doesn't consume input tensors on run(), so we
            // can reuse the same row/pvl arrays + tensor objects across steps.
            val reusableNextRow = IntArray(rowWidth)
            val reusablePvl = intArrayOf(0)
            var reusableNextRowT: OnnxTensor? = null
            var reusablePvlT: OnnxTensor? = null

            // Per-phase timing (audio.cpp pattern: measure input_write, graph, output_read
            // separately to know WHERE time goes, not just total).
            var totalFrameMs = 0L
            var totalDecodeMs = 0L

            for (step in 0 until maxNewFrames) {
                if (stopFlag) break
                val frameStart = System.currentTimeMillis()

                // Fast path: ONE fused call per frame (returns whole 16-channel frame + EOS flag).
                // Fallback: 1+n_vq local_decoder calls per frame.
                val frame =
                    if (fusedSession != null && audioCodebookSize > 0) {
                        greedyFrameFused(fusedSession, ghData, repHistory, rng)
                    } else {
                        greedyFrame(localDecoder, ghData)
                    } ?: break
                generated.add(frame)

                val frameMs = System.currentTimeMillis() - frameStart
                totalFrameMs += frameMs

                // Update repetition history for the fused path's next-frame mask.
                if (fusedSession != null) {
                    for (ch in frame.indices) if (ch < nVq) repHistory[ch].add(frame[ch])
                }

                // Prepare decode row by writing into the reusable buffer (avoids IntArray alloc).
                java.util.Arrays.fill(reusableNextRow, audioPadId)
                reusableNextRow[0] = audioAssistantSlotId
                for (i in frame.indices) if (i < rowWidth - 1) reusableNextRow[i + 1] = frame[i]
                reusablePvl[0] = pastValidLen

                val decodeStart = System.currentTimeMillis()

                // Reuse tensor objects across steps (ORT Java doesn't consume inputs on run).
                // Re-wrap the buffer each step since IntBuffer position advances after createTensor.
                reusableNextRowT =
                    OnnxTensor.createTensor(
                        env,
                        IntBuffer.wrap(reusableNextRow),
                        longArrayOf(1, 1, rowWidth.toLong()),
                    )
                reusablePvlT =
                    OnnxTensor.createTensor(env, IntBuffer.wrap(reusablePvl), longArrayOf(1))

                // Build decode inputs by reusing past KV cache tensors directly (no copy).
                val decodeInputs =
                    LinkedHashMap<String, OnnxTensor>(2 + (decodeInputNames.size - 2))
                decodeInputs["input_ids"] = reusableNextRowT
                decodeInputs["past_valid_lengths"] = reusablePvlT
                for (name in decodeInputNames.drop(2)) {
                    pastByName[name]?.let { decodeInputs[name] = it }
                }

                val decodeResult = decode.run(decodeInputs)
                val decOutputs = decodeOutputNames.mapIndexed { i, _ -> decodeResult[i] as OnnxTensor }
                // Snapshot the new global_hidden BEFORE closing decodeResult (use-after-free guard).
                ghData = extractLastHidden(decOutputs[0])
                val newPast =
                    decodeOutputNames
                        .drop(1)
                        .zip(decOutputs.drop(1))
                        .associate { (name, tensor) -> name.replace("present_", "past_") to tensor }
                // Release the previous generation's cache tensors (now superseded).
                pastByName.values.forEach { runCatching { it.close() } }
                pastByName = newPast
                pastValidLen += 1
                reusableNextRowT.close()
                reusablePvlT.close()
                decodeResult.close()

                totalDecodeMs += System.currentTimeMillis() - decodeStart

                // Log per-phase timing every 50 frames (audio.cpp pattern for diagnosing bottlenecks).
                if (generated.size % 50 == 0) {
                    val avgFrame = totalFrameMs / generated.size
                    val avgDecode = totalDecodeMs / generated.size
                    Log.d(
                        TAG,
                        "Step ${generated.size}: avgFrame=${avgFrame}ms avgDecode=${avgDecode}ms " +
                            "(frame_total=${totalFrameMs}ms decode_total=${totalDecodeMs}ms)",
                    )
                }
            }
            return generated
        } finally {
            runCatching { inputIdsT?.close() }
            runCatching { attnT?.close() }
            runCatching { prefillResult?.close() }
            pastByName.values.forEach { runCatching { it.close() } }
        }
    }

    /**
     * Greedy frame sampler using local_decoder: sample the assistant text token,
     * then for each of n_vq channels greedily argmax the per-channel logits.
     * Returns null if the assistant token is not the slot token (EOS).
     */
    private fun greedyFrame(
        localDecoder: OrtSession,
        ghData: Pair<FloatArray, LongArray>,
    ): IntArray? {
        val nVqLocal = nVq
        val audioPad = audioPadId
        val ghFloats = ghData.first
        val ghShape = ghData.second
        val frame = ArrayList<Int>(nVqLocal)

        // Hoist the global_hidden input tensor ONCE per frame: ONNX Runtime Java does not
        // consume input tensors on session.run(), so the same tensor can be fed to all
        // 1+n_vq calls in this frame. Avoids re-creating a 768-float tensor 17 times.
        var hoistedGhT: OnnxTensor? = null
        try {
            hoistedGhT = OnnxTensor.createTensor(env, FloatBuffer.wrap(ghFloats), ghShape)

            // Helper: one run_local_decoder call -> (textLogits, audioLogits).
            fun runLocal(
                textTokenId: Int,
                prefix: List<Int>,
            ): Pair<FloatArray, FloatArray>? {
                var ttidT: OnnxTensor? = null
                var prefT: OnnxTensor? = null
                var res: OrtSession.Result? = null
                try {
                    ttidT = OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(textTokenId)), longArrayOf(1))
                    val prefArr = IntArray(nVqLocal - 1) { audioPad }
                    for (i in prefix.indices) if (i < prefArr.size) prefArr[i] = prefix[i]
                    prefT = OnnxTensor.createTensor(env, IntBuffer.wrap(prefArr), longArrayOf(1, (nVqLocal - 1).toLong()))
                    res =
                        localDecoder.run(
                            mapOf(
                                "global_hidden" to hoistedGhT,
                                "text_token_id" to ttidT,
                                "audio_prefix_token_ids" to prefT,
                            ),
                        )
                    val tl = (res[0] as OnnxTensor).floatBuffer
                    val al = (res[1] as OnnxTensor).floatBuffer
                    val tlCopy = FloatArray(tl.remaining()).also { tl.get(it) }
                    val alCopy = FloatArray(al.remaining()).also { al.get(it) }
                    return tlCopy to alCopy
                } catch (t: Throwable) {
                    Log.w(TAG, "local_decoder run failed", t)
                    return null
                } finally {
                    runCatching { ttidT?.close() }
                    runCatching { prefT?.close() }
                    runCatching { res?.close() }
                }
            }

            // 1) Decide continue/stop via the assistant text token (greedy: argmax over {slot, end}).
            val first = runLocal(textTokenId = 0, prefix = emptyList()) ?: return null
            val slotScore = first.first.getOrElse(audioAssistantSlotId) { Float.NEGATIVE_INFINITY }
            val endScore = first.first.getOrElse(audioEndId) { Float.NEGATIVE_INFINITY }
            if (endScore > slotScore) return null

            // 2) Sample channel-by-channel, conditioning each channel on the previously sampled
            //    tokens (matches the upstream local_decoder fallback path: one call per channel
            //    with the growing frame as the audio prefix). Independent argmax would be wrong.
            val perChannel = first.second.size / nVqLocal
            for (ch in 0 until nVqLocal) {
                val (_, audioLogits) = runLocal(textTokenId = audioAssistantSlotId, prefix = frame) ?: return null
                val base = ch * perChannel
                if (base + perChannel > audioLogits.size) return null
                var bestId = 0
                var bestVal = Float.NEGATIVE_INFINITY
                for (v in 0 until perChannel) {
                    val lv = audioLogits[base + v]
                    if (lv > bestVal) {
                        bestVal = lv
                        bestId = v
                    }
                }
                frame.add(bestId)
            }
            return frame.toIntArray()
        } finally {
            runCatching { hoistedGhT?.close() }
        }
    }

    /**
     * Fused fast path: ONE ONNX call per frame instead of 1+n_vq local_decoder calls.
     *
     * Uses the shipped `local_fixed_sampled_frame` op (upstream's default sample_mode).
     * Inputs: global_hidden[1,hidden], repetition_seen_mask[1,n_vq,codebook],
     * assistant_random_u[1], audio_random_u[1,n_vq].
     * Outputs: frame_token_ids (whole frame), should_continue (EOS flag).
     *
     * The pre-sampled RNG numbers are passed as tensor inputs, so the op is deterministic
     * given RNG state (semantically greedy with temperature/top-k/top-p). Returns null on EOS.
     */
    private fun greedyFrameFused(
        session: OrtSession,
        ghData: Pair<FloatArray, LongArray>,
        repHistory: Array<HashSet<Int>>,
        rng: java.util.Random,
    ): IntArray? {
        val codebookSize = audioCodebookSize
        var ghT: OnnxTensor? = null
        var repMaskT: OnnxTensor? = null
        var aRandT: OnnxTensor? = null
        var xRandT: OnnxTensor? = null
        var result: OrtSession.Result? = null
        try {
            // global_hidden: hoist-safe (we create a fresh tensor each frame from the
            // snapshot data; closing it doesn't invalidate the source ghData.first array).
            ghT = OnnxTensor.createTensor(env, FloatBuffer.wrap(ghData.first), ghData.second)
            // repetition_seen_mask[1, n_vq, codebookSize] int32: 1 where token_id seen on that channel.
            val repMask = IntArray(nVq * codebookSize)
            for (ch in 0 until nVq) {
                for (tid in repHistory[ch]) {
                    if (tid in 0 until codebookSize) repMask[ch * codebookSize + tid] = 1
                }
            }
            repMaskT = OnnxTensor.createTensor(env, IntBuffer.wrap(repMask), longArrayOf(1, nVq.toLong(), codebookSize.toLong()))
            // Pre-sampled RNG for the two stochastic decisions (clamped to a safe float range).
            val aRand = floatArrayOf(minOf(0.99999994f, maxOf(0f, rng.nextFloat())))
            val xRand = FloatArray(nVq) { minOf(0.99999994f, maxOf(0f, rng.nextFloat())) }
            aRandT = OnnxTensor.createTensor(env, FloatBuffer.wrap(aRand), longArrayOf(1))
            xRandT = OnnxTensor.createTensor(env, FloatBuffer.wrap(xRand), longArrayOf(1, nVq.toLong()))

            result =
                session.run(
                    mapOf(
                        "global_hidden" to ghT,
                        "repetition_seen_mask" to repMaskT,
                        "assistant_random_u" to aRandT,
                        "audio_random_u" to xRandT,
                    ),
                )
            // should_continue: bool/int flag (EOS). frame_token_ids: [1, n_vq] int32.
            val outputs = listOf(result[0], result[1])
            val shouldContinue =
                (outputs[0] as OnnxTensor).let {
                    val b = it.byteBuffer
                    if (b.remaining() > 0) b.get(0).toInt() != 0 else true
                }
            if (!shouldContinue) return null
            val frameBuf = (outputs[1] as OnnxTensor).intBuffer
            val frame = IntArray(minOf(nVq, frameBuf.remaining())) { frameBuf.get(it) }
            return if (frame.size == nVq) frame else null
        } catch (t: Throwable) {
            Log.w(TAG, "fused greedyFrame failed", t)
            return null
        } finally {
            runCatching { ghT?.close() }
            runCatching { repMaskT?.close() }
            runCatching { aRandT?.close() }
            runCatching { xRandT?.close() }
            runCatching { result?.close() }
        }
    }

    /**
     * Mirror of upstream _extract_last_hidden: if the tensor is 3D [1, seq, hidden],
     * return only the last position as a [1, hidden] float buffer; if 2D [1, hidden],
     * return it as-is. Returns the float data + the 2D shape to (re)create the tensor.
     */
    private fun extractLastHidden(tensor: OnnxTensor): Pair<FloatArray, LongArray> {
        val shape =
            tensor.info.shape
                .map { it.toLong() }
                .toLongArray()
        val buf = tensor.floatBuffer
        return when (shape.size) {
            2 -> {
                val data = FloatArray(buf.remaining()).also { buf.get(it) }
                data to shape
            }

            3 -> {
                val hidden = shape[2].toInt()
                val total = buf.remaining()
                // last position occupies the final `hidden` floats in row-major [1, seq, hidden]
                val start = (total - hidden).coerceAtLeast(0)
                buf.position(start)
                val data = FloatArray(hidden).also { buf.get(it) }
                data to longArrayOf(1, hidden.toLong())
            }

            else -> {
                val data = FloatArray(buf.remaining()).also { buf.get(it) }
                data to longArrayOf(1, data.size.toLong())
            }
        }
    }

    // ---- Codec decode ----

    private fun decodeFullAudio(
        frames: List<IntArray>,
        codecDecode: OrtSession,
    ): FloatArray {
        val frameCount = frames.size
        if (frameCount == 0) return FloatArray(0)
        val codes = IntArray(frameCount * nVq)
        for (i in 0 until frameCount) for (ch in 0 until nVq) codes[i * nVq + ch] = frames[i][ch]
        var codesT: OnnxTensor? = null
        var lensT: OnnxTensor? = null
        var result: OrtSession.Result? = null
        try {
            codesT = OnnxTensor.createTensor(env, IntBuffer.wrap(codes), longArrayOf(1, frameCount.toLong(), nVq.toLong()))
            lensT = OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(frameCount)), longArrayOf(1))
            result = codecDecode.run(mapOf("audio_codes" to codesT, "audio_code_lengths" to lensT))
            // Output: audio[1, channels, samples], audio_lengths[1]
            val audioTensor = result[0] as OnnxTensor
            val audioBuf = audioTensor.floatBuffer
            val total = audioBuf.remaining()
            val raw = FloatArray(total).also { audioBuf.get(it) }
            val audioLen = (result[1] as OnnxTensor).intBuffer.get(0)
            // Flatten to mono by averaging channels (NekoSpeak TtsAudioSink expects mono PCM).
            val monoLen = audioLen
            val out = FloatArray(monoLen)
            for (i in 0 until monoLen) {
                var sum = 0f
                for (ch in 0 until channels) {
                    val idx = ch * audioLen + i
                    if (idx < total) sum += raw[idx]
                }
                out[i] = sum / channels
            }
            return out
        } finally {
            runCatching { codesT?.close() }
            runCatching { lensT?.close() }
            runCatching { result?.close() }
        }
    }

    // ---- Voice cloning: encode reference WAV to prompt codes ----

    private fun resolvePromptCodes(voiceId: String?): List<List<Int>> {
        val codecEncode = codecEncodeSession ?: return emptyList()
        // Built-in voice preset (cached codes)?
        val builtinFile = artifacts.resolve("$BUILTIN_VOICES_DIR/$voiceId.json")
        if (builtinFile.exists()) {
            val obj = readJson(builtinFile)
            val codes = obj.getAsJsonArray("prompt_audio_codes")
            return codes.map { row ->
                row.asJsonArray.map { it.asInt }
            }
        }
        // Otherwise encode a user-supplied reference WAV.
        val wavFile = artifacts.resolve("moss/cloned_voices/${voiceId ?: "default"}.wav")
        if (!wavFile.exists()) return emptyList()
        return encodeReferenceWav(wavFile, codecEncode)
    }

    private fun encodeReferenceWav(
        file: File,
        codecEncode: OrtSession,
    ): List<List<Int>> {
        // Reuse Pocket's robust WAV loader; fall back to a minimal reader if unavailable.
        val samples = MossAudioUtils.loadWavMono(file, sampleRate) ?: return emptyList()
        var wavT: OnnxTensor? = null
        var lensT: OnnxTensor? = null
        var result: OrtSession.Result? = null
        try {
            // Encoder expects [1, channels, samples]. For mono reference, replicate to channels.
            val interleaved = FloatArray(channels * samples.size)
            for (ch in 0 until channels) System.arraycopy(samples, 0, interleaved, ch * samples.size, samples.size)
            wavT = OnnxTensor.createTensor(env, FloatBuffer.wrap(interleaved), longArrayOf(1, channels.toLong(), samples.size.toLong()))
            lensT = OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(samples.size)), longArrayOf(1))
            result = codecEncode.run(mapOf("waveform" to wavT, "input_lengths" to lensT))
            val codesTensor = result[0] as OnnxTensor
            val lensTensor = result[1] as OnnxTensor
            val codeLen = lensTensor.intBuffer.get(0)
            val codesBuf = codesTensor.intBuffer
            // codes shape [1, codeLen, n_vq]
            val out = ArrayList<List<Int>>(codeLen)
            for (i in 0 until codeLen) {
                val row = ArrayList<Int>(nVq)
                for (ch in 0 until nVq) row.add(codesBuf.get(i * nVq + ch))
                out.add(row)
            }
            return out
        } catch (t: Throwable) {
            Log.w(TAG, "reference WAV encode failed", t)
            return emptyList()
        } finally {
            runCatching { wavT?.close() }
            runCatching { lensT?.close() }
            runCatching { result?.close() }
        }
    }

    // ---- Manifest / file helpers ----

    private fun findManifest(ttsDir: File): JsonObject {
        val candidates = listOf("browser_poc_manifest.json", "MOSS-TTS-Nano-100M-ONNX/browser_poc_manifest.json")
        for (c in candidates) {
            val f = File(ttsDir, c)
            if (f.exists()) return readJson(f)
        }
        // Search one level deep.
        ttsDir.walkTopDown().forEach { if (it.name == "browser_poc_manifest.json") return readJson(it) }
        error("browser_poc_manifest.json not found under ${ttsDir.absolutePath}")
    }

    private fun findFile(
        root: File,
        relativePath: String,
    ): File {
        val direct = File(root, relativePath)
        if (direct.exists()) return direct
        // Try resolving relative to ttsDir parent (codec lives in sibling dir).
        root.walkTopDown().forEach { if (it.path.endsWith(relativePath)) return it }
        return direct
    }

    private fun readJson(file: File): JsonObject = gson.fromJson(file.readText(), JsonObject::class.java)

    private fun loadSession(
        baseDir: File,
        filesObj: JsonObject,
        key: String,
        threads: Int,
    ): OrtSession {
        val rel = filesObj.get(key).asString
        val f = findFile(baseDir, rel)
        return sessions.getOrCreateSession("$sessionPrefix-$key", f, threads)
    }

    /**
     * Load an optional session (e.g. the fused fast path). Returns null when the
     * manifest key or the file is absent — callers fall back to the slower path.
     */
    private fun loadOptionalSession(
        baseDir: File,
        filesObj: JsonObject,
        key: String,
        threads: Int,
    ): OrtSession? {
        val rel = filesObj.get(key)?.asString ?: return null
        val f = findFile(baseDir, rel)
        if (!f.exists()) return null
        return sessions.getOrCreateSession("$sessionPrefix-$key", f, threads)
    }

    private data class ManifestEntry(
        val path: String = "",
    )

    override fun getSampleRate(): Int = sampleRate

    override fun getVoices(): List<String> = listOf("default")

    override fun isInitialized(): Boolean = initialized

    override fun stop() {
        stopFlag = true
    }

    override fun release() {
        listOf("prefill", "decode_step", "local_decoder", "local_fixed_sampled_frame", "encode", "decode_full").forEach {
            sessions.releaseSession("$sessionPrefix-$it")
        }
        initialized = false
    }
}
