package com.nekospeak.tts.engine

import android.os.Bundle
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in engine benchmark. No service routing, default voice mutation, or fallback renderer. */
class CatalogBenchmarkTest {
    @Test
    fun measureCatalog() = runBlocking {
        val ins = InstrumentationRegistry.getInstrumentation()
        val ctx = ins.targetContext
        val args = InstrumentationRegistry.getArguments()
        val ids = args.getString("catalogModels")
        assumeTrue(ids != null && ctx.packageName.endsWith(".handsetqa"))
        val folder = File(ctx.filesDir, "catalog-benchmark").also { it.mkdirs() }
        val failures = mutableListOf<String>()
        val samples =
            mapOf(
                "de" to "Die Kinder lesen nach der Schule ein Buch.",
                "en" to "The children read a book together after school.",
                "zh" to "今天早上孩子们去学校上课。",
                "es" to "Los niños leen un libro después de la escuela.",
                "fr" to "Les enfants lisent un livre après la classe.",
                "ja" to "子供たちは学校の後で本を読みます。",
                "it" to "I bambini leggono un libro dopo la scuola.",
                "pt" to "As crianças leem um livro depois da escola.",
            )
        fun now() = SystemClock.elapsedRealtimeNanos() / 1e6
        for (id in ids!!.split(',')) {
            val started = now()
            var engine: TtsEngine? = null
            try {
                check(
                    id == EngineSelection.BUNDLED_PIPER ||
                        ModelRepository.speechModels.any { it.id == id },
                )
                val e = EngineFactory.createEngine(ctx, id)
                engine = e
                check(e.initialize()) { "failed initialization" }
                val init = now() - started
                val voices = e.getVoices()
                val langs =
                    if(id==PhononLibrary.MULTI) PhononLibrary.starters.map{it.language}.distinct().sorted()
                    else if (id == "kokoro_v1.0")
                        voices
                            .filter(KokoroVoiceCatalog::isKokoroVoiceId)
                            .map { ReaderVoices.voiceIdToLocale(it).language }
                            .distinct()
                            .sorted()
                    else
                        listOf(
                            if (id.startsWith("indic_tiny_")) id.substringAfterLast('_') else "en",
                        )
                for (lang in langs) {
                    val v =
                        voices.firstOrNull { ReaderVoices.voiceIdToLocale(it).language == lang }
                            ?: error("no $lang voice")
                    val text = samples[lang] ?: IndicSamples.byLanguage.getValue(lang)
                    val sr = e.getSampleRate()
                    repeat(3) { i ->
                        val pcm = mutableListOf<FloatArray>()
                        var first = -1.0
                        val t = now()
                        e.synthesize(
                            SynthesisRequest(text, v, 1f, lang),
                            object : TtsAudioSink {
                                override fun getSampleRate() = sr

                                override fun isCancelled() = false

                                override fun onAudioAvailable(samples: FloatArray): Boolean {
                                    if (first < 0 && samples.any { kotlin.math.abs(it) > 1e-5f })
                                        first = now() - t
                                    pcm += samples.copyOf()
                                    return true
                                }
                            },
                        )
                        val ms = now() - t
                        val frames = pcm.sumOf { it.size }
                        check(
                            first >= 0 && frames > 0 && pcm.all { a -> a.all { it.isFinite() } },
                        ) {
                            "No valid PCM: $id $lang"
                        }
                        val row =
                            JSONObject()
                                .put("model", id)
                                .put("lang", lang)
                                .put("voice", v)
                                .put("engine", e.javaClass.simpleName)
                                .put("inventory", voices.size)
                                .put("i", i)
                                .put("initMs", init)
                                .put("firstMs", first)
                                .put("ms", ms)
                                .put("frames", frames)
                                .put("hz", sr)
                                .put("rtf", ms * sr / (1000.0 * frames))
                        ins.sendStatus(
                            0,
                            Bundle().apply { putString("stream", "\nCATALOG $row\n") },
                        )
                        if (i == 0) {
                            val size = frames * 2
                            val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                            h.put("RIFF".toByteArray())
                                .putInt(36 + size)
                                .put("WAVEfmt ".toByteArray())
                                .putInt(16)
                                .putShort(1)
                                .putShort(1)
                                .putInt(sr)
                                .putInt(sr * 2)
                                .putShort(2)
                                .putShort(16)
                                .put("data".toByteArray())
                                .putInt(size)
                            File(folder, "$id-$lang.wav").outputStream().use { out ->
                                out.write(h.array())
                                pcm.forEach { out.write(Pcm16.encode(it, false)) }
                            }
                        }
                    }
                }
            } catch (ex: Exception) {
                failures += "$id: $ex"
                ins.sendStatus(
                    0,
                    Bundle().apply { putString("stream", "\nCATALOG_ERROR $id: $ex\n") },
                )
            } finally {
                engine?.release()
            }
        }
        check(failures.isEmpty()) { failures.joinToString() }
    }
}
