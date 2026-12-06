package com.nekospeak.tts.engine

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Golden values come from executed upstream Misaki; tests the shipping entry point. */
@RunWith(AndroidJUnit4::class)
class KokoroPronunciationTest {
    @Test fun tokenizerCompilesOnAndroidAndKeepsUrlTogether() {
        val tokens = tokenizerWordsForTest("Visit https://example.com/path.")
        assertEquals(listOf("Visit", "https://example.com/path", "."), tokens)
    }

    @Test fun tieMarkersAreOptInSoPiperAndKittenKeepRawIpa() =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            Phonemizer(context).load()
            val wrapper = EspeakWrapper()
            assertTrue(wrapper.initializeSafe(context.filesDir.absolutePath) > 0)
            val tied = wrapper.textToPhonemesSafe("time", "en-us", tie = true)
            val raw = wrapper.textToPhonemesSafe("time", "en-us")
            assertTrue("Misaki needs the diphthong tie, got $tied", tied.contains("a^ɪ"))
            assertFalse("Raw model frontends must not receive ties: $raw", raw.contains('^'))
            assertEquals(raw, tied.replace("^", ""))
        }

    @Test fun productionEnglishMatchesTheConfiguredUpstreamFallback() =
        runBlocking {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val context = instrumentation.targetContext
            val phonemizer = Phonemizer(context)
            phonemizer.load()
            val cases =
                JSONObject(
                    instrumentation.context.assets
                        .open("misaki_fixtures/english_routing.json")
                        .bufferedReader()
                        .use { it.readText() },
                ).getJSONArray("cases")
            val failures = mutableListOf<String>()
            val evidence = File(context.getExternalFilesDir(null), "kokoro-pronunciation.tsv")
            evidence.writeText("language\tfallback\ttext\tactual\texpected\telapsedMs\n")
            var executed = 0
            for (i in 0 until cases.length()) {
                val case = cases.getJSONObject(i)
                val language = case.getString("language")
                val variant = if (language == "en-gb") "en_gb" else "en_us"
                val directory = File(context.filesDir, "misaki_bart/$variant")
                val fallback =
                    if (listOf("encoder_model.onnx", "decoder_model.onnx", "config.json")
                            .all { File(directory, it).isFile }
                    ) {
                        "bart"
                    } else {
                        "espeak"
                    }
                if (case.getString("fallback") != fallback) continue
                val text = case.getString("text")
                val expected = case.getString("phonemes")
                val start = System.nanoTime()
                val actual = phonemizer.phonemize(text, language)
                val elapsedMs = (System.nanoTime() - start) / 1_000_000
                Log.i(
                    "KokoroPronunciation",
                    "$language fallback=$fallback text=$text phonemes=$actual expected=$expected elapsedMs=$elapsedMs",
                )
                evidence.appendText("$language\t$fallback\t$text\t$actual\t$expected\t$elapsedMs\n")
                if (actual != expected) failures += "$language/$fallback '$text': expected <$expected>, got <$actual>"
                executed++
            }
            assertTrue("Expected 14 executed cases, got $executed", executed == 14)
            assertTrue(failures.joinToString("\n"), failures.isEmpty())
        }
}
