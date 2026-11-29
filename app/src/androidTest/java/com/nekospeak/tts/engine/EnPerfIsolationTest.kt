package com.nekospeak.tts.engine

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nekospeak.tts.engine.misaki.G2P
import com.nekospeak.tts.engine.misaki.Lexicon
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Diagnostic for the English phonemization cost reported by LanguageLatencyTest
 * (en ~1711 ms average AFTER warm-up, vs ko ~59 ms and vi ~95 ms).
 *
 * Runs inside the app process, so it can read `filesDir` directly - `run-as` is
 * unavailable because the installed package is not debuggable, which is why the
 * BART model's presence could not be established from outside.
 *
 * The point of this test is the LOGGED timings; the assertion only pins that the
 * English path still produces output, so this cannot pass while the path is broken.
 * Runtime for the JVM suite matters, so it stays deliberately small.
 */
@RunWith(AndroidJUnit4::class)
class EnPerfIsolationTest {
    private val tag = "EnPerfIsolation"

    private val sample =
        "The quick brown fox jumps over the lazy dog while reading a well-known record about " +
            "object storage, and the minute details of wind and bass usage are worth 1,000 dollars."

    @Test
    fun englishCostIsIsolated() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // ---- 1. Which optional models are actually present on THIS device? ----
        // BartFallback reads filesDir/misaki_bart/{en_us,en_gb}; if these are absent it
        // returns null and the English path falls through to eSpeak instead.
        for (british in listOf(false, true)) {
            val name = if (british) "en_gb" else "en_us"
            val dir = File(context.filesDir, "misaki_bart/$name")
            val kids = dir.list()?.joinToString(",") ?: "none"
            Log.i(tag, "BART $name exists=${dir.exists()} files=[$kids]")
        }
        Log.i(tag, "filesDir entries=[${context.filesDir.list()?.joinToString(",") ?: "none"}]")

        // ---- 2. Warm, then time repeated English phonemization ----
        val phonemizer = Phonemizer(context)
        val warm = phonemizer.phonemize(sample, "en")
        Log.i(tag, "EN warm output length=${warm.length}")

        val enTimes =
            (1..5).map {
                val start = System.nanoTime()
                phonemizer.phonemize(sample, "en")
                (System.nanoTime() - start) / 1_000_000
            }
        Log.i(tag, "EN steady times(ms)=$enTimes avg=${enTimes.average()}")

        // ---- 3. Control: same Phonemizer instance, a language with a cheap path ----
        val koTimes =
            (1..5).map {
                val start = System.nanoTime()
                phonemizer.phonemize("안녕하세요 세계 여러분 오늘은 좋은 날입니다 반갑습니다", "ko")
                (System.nanoTime() - start) / 1_000_000
            }
        Log.i(tag, "KO control times(ms)=$koTimes avg=${koTimes.average()}")

        // ---- 4. Second English instance: does a fresh Phonemizer pay it again? ----
        val fresh = Phonemizer(context)
        val freshStart = System.nanoTime()
        fresh.phonemize(sample, "en")
        Log.i(tag, "EN cold(first call, fresh instance) ms=${(System.nanoTime() - freshStart) / 1_000_000}")

        // ---- 5. Direct eSpeak cost. Decisive for which bug this is:
        //         ~1000ms for ONE call => eSpeak re-initialises per invocation.
        //         ~1ms per call      => English simply makes many calls (per-OOV-token).
        // textToPhonemesSafe is an instance method; only isReady() is on the companion.
        // Native init state lives on the companion, so this instance reuses whatever
        // the Phonemizer above already initialised.
        val espeakProbe = EspeakWrapper()
        Log.i(tag, "eSpeak ready=${EspeakWrapper.isReady()}")
        val singleStart = System.nanoTime()
        val singleOut = espeakProbe.textToPhonemesSafe("hello", "en-us")
        Log.i(tag, "espeak single ms=${(System.nanoTime() - singleStart) / 1_000_000} out='$singleOut'")
        val espeakReps =
            (1..5).map {
                val start = System.nanoTime()
                espeakProbe.textToPhonemesSafe("hello", "en-us")
                (System.nanoTime() - start) / 1_000_000
            }
        Log.i(tag, "espeak repeated(ms)=$espeakReps")

        // ---- 6. Common in-lexicon words vs the OOV-heavy sample. If this stays fast while
        //         the sample costs ~1s, the cost is per-OOV-token fallback invocation. ----
        val common = "the cat sat on the mat and a dog ran"
        phonemizer.phonemize(common, "en")
        val commonTimes =
            (1..3).map {
                val start = System.nanoTime()
                phonemizer.phonemize(common, "en")
                (System.nanoTime() - start) / 1_000_000
            }
        Log.i(tag, "EN common-only(ms)=$commonTimes avg=${commonTimes.average()}")

        // ---- 7. THE DECISIVE SPLIT. EnPosParityTest measures G2P with fallback = null,
        //         so the fallback lambda has never been timed. Compare a bare G2P (what the
        //         JVM test measures) against the production Phonemizer on the same text.
        //         Fast bare G2P + slow Phonemizer => the cost is the fallback lambda.
        val lex = Lexicon(com.nekospeak.tts.engine.misaki.AndroidG2pResources(context), british = false)
        runBlocking { lex.load() }
        val bare = G2P(lex, fallback = null, unk = "")
        bare.phonemize(sample)
        val bareTimes =
            (1..3).map {
                val start = System.nanoTime()
                bare.phonemize(sample)
                (System.nanoTime() - start) / 1_000_000
            }
        Log.i(tag, "G2P bare(fallback=null)(ms)=$bareTimes avg=${bareTimes.average()}")

        // Same G2P object shape but WITH the production-style espeak fallback, to see
        // whether reaching the fallback is what costs the second.
        val withFb =
            G2P(
                lex,
                fallback = { word -> espeakProbe.textToPhonemesSafe(word, "en-us") },
                unk = "",
            )
        withFb.phonemize(sample)
        val fbTimes =
            (1..3).map {
                val start = System.nanoTime()
                withFb.phonemize(sample)
                (System.nanoTime() - start) / 1_000_000
            }
        Log.i(tag, "G2P with-espeak-fallback(ms)=$fbTimes avg=${fbTimes.average()}")

        // Smoke assertion so this test cannot pass on a broken path.
        assertFalse("English phonemization produced no output", warm.isBlank())
    }
}
