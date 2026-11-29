package com.nekospeak.tts.engine.misaki

import com.nekospeak.tts.data.EngineSettings
import com.nekospeak.tts.data.engineSettings

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.nekospeak.tts.engine.OnnxRuntimeManager
import java.io.File
import java.nio.LongBuffer

/**
 * Misaki FallbackNetwork's greedy BART decoder, using the actual downloaded
 * konecth/PeterReid ONNX contract (attention masks included).
 *
 * Config vocab strings include their FOUR reserved positions: indices are already
 * token IDs. Adding another four shifts every character and corrupts pronunciation.
 * Upstream model.generate() defaults to max_length=20, with forced EOS at the end;
 * max_position_embeddings=64 is the context capacity, not the generation length.
 *
 * Sessions are owned by OnnxRuntimeManager. Missing optional files return null so
 * Phonemizer can use Misaki's mapped eSpeak fallback. A failed load is retryable.
 */
class BartFallback(
    private val context: Context,
    private val british: Boolean,
    private val prefs: EngineSettings = engineSettings(context),
) {
    private data class Vocab(
        val grapheme_chars: String = "",
        val phoneme_chars: String = "",
        val vocab_size: Int = 0,
        val max_position_embeddings: Int = 64,
    )

    private data class Models(
        val encoder: OrtSession,
        val decoder: OrtSession,
        val vocab: Vocab,
    ) {
        val graphemeIds = vocab.grapheme_chars.withIndex().associate { it.value to it.index.toLong() }
    }

    private var loaded: Models? = null

    private fun loadModels(): Models? {
        loaded?.let { return it }
        val variant = if (british) "en_gb" else "en_us"
        val directory = File(context.filesDir, "misaki_bart/$variant")
        val encoderFile = File(directory, "encoder_model.onnx")
        val decoderFile = File(directory, "decoder_model.onnx")
        val configFile = File(directory, "config.json")
        if (!listOf(encoderFile, decoderFile, configFile).all { it.isFile }) return null
        val vocab = configFile.reader().use { Gson().fromJson(it, Vocab::class.java) }
        require(vocab.grapheme_chars.startsWith("____") && vocab.phoneme_chars.startsWith("____")) {
            "BART config must retain reserved vocabulary positions"
        }
        require(vocab.vocab_size >= maxOf(vocab.grapheme_chars.length, vocab.phoneme_chars.length))
        val threads = prefs.cpuThreads
        val encoder = OnnxRuntimeManager.getOrCreateSession("misaki-bart-enc-$variant", encoderFile, threads)
        val decoder = OnnxRuntimeManager.getOrCreateSession("misaki-bart-dec-$variant", decoderFile, threads)
        require(encoder.inputNames == setOf("input_ids", "attention_mask")) { "Unexpected BART encoder inputs" }
        require(decoder.inputNames == setOf("input_ids", "encoder_hidden_states", "encoder_attention_mask")) {
            "Unexpected BART decoder inputs"
        }
        return Models(encoder, decoder, vocab).also { loaded = it }
    }

    @Synchronized
    operator fun invoke(word: String): Pair<String, Int>? {
        return try {
            val models = loadModels() ?: return null
            // Never silently pronounce a truncated name.
            if (word.length + 2 > models.vocab.max_position_embeddings) return null
            val inputIds = longArrayOf(1L) + word.map { models.graphemeIds[it] ?: 3L }.toLongArray() + 2L
            val shape = longArrayOf(1L, inputIds.size.toLong())
            val environment = OnnxRuntimeManager.getEnvironment()
            OnnxTensor.createTensor(environment, LongBuffer.wrap(inputIds), shape).use { input ->
                OnnxTensor.createTensor(environment, LongBuffer.wrap(LongArray(inputIds.size) { 1L }), shape).use { mask ->
                    models.encoder.run(mapOf("input_ids" to input, "attention_mask" to mask)).use { encoded ->
                        val hidden = encoded[0] as OnnxTensor
                        val decoded = mutableListOf(1L)
                        // At position 19 upstream forces EOS. It contributes no phonemes.
                        while (decoded.size < 19) {
                            val next =
                                OnnxTensor
                                    .createTensor(
                                        environment,
                                        LongBuffer.wrap(decoded.toLongArray()),
                                        longArrayOf(1L, decoded.size.toLong()),
                                    ).use { decoderInput ->
                                        models.decoder
                                            .run(
                                                mapOf(
                                                    "input_ids" to decoderInput,
                                                    "encoder_hidden_states" to hidden,
                                                    "encoder_attention_mask" to mask,
                                                ),
                                            ).use { result ->
                                                val logits = (result[0] as OnnxTensor).floatBuffer
                                                val offset = (decoded.size - 1) * models.vocab.vocab_size
                                                (0 until models.vocab.vocab_size).maxBy { logits.get(offset + it) }.toLong()
                                            }
                                    }
                            if (next == 2L) break
                            decoded.add(next)
                        }
                        val phonemes =
                            buildString {
                                for (id in decoded) {
                                    if (id > 3) {
                                        models.vocab.phoneme_chars
                                            .getOrNull(id.toInt())
                                            ?.let { append(it) }
                                    }
                                }
                            }
                        phonemes.takeIf { it.isNotEmpty() }?.let { it to 1 }
                    }
                }
            }
        } catch (failure: Exception) {
            Log.w("BartFallback", "BART unavailable; using mapped eSpeak fallback", failure)
            null
        }
    }
}
