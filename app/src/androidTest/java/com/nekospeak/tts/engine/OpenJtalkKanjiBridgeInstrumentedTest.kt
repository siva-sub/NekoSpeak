package com.nekospeak.tts.engine

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonParser
import com.nekospeak.tts.engine.misaki.JaG2P
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pins the Japanese kanji bridge on a real device.
 *
 * This path calls JNI, so it cannot be covered by a JVM test: kanji text goes to Open J Talk's
 * JNI `textToKanaNative` (NJD node readings), the kana is then fed to the misaki cutlet port, and
 * the result must match upstream cutlet's phonemes. Expected values come from
 * scripts/g2p/gen_ja_kanji_bridge_fixtures.py, never hand-typed.
 */
@RunWith(AndroidJUnit4::class)
class OpenJtalkKanjiBridgeInstrumentedTest {
    private lateinit var wrapper: OpenJtalkWrapper
    private lateinit var cutlet: JaG2P

    @Before
    fun setUp() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        wrapper = OpenJtalkWrapper()
        assertTrue(
            "Open J Talk must initialize (libopenjtalkjni.so + open_jtalk_dic)",
            wrapper.initializeSafe(target),
        )
        assertTrue("isReady should be true after initialize", OpenJtalkWrapper.isReady())
        cutlet = JaG2P()
        cutlet.loadDictionary(com.nekospeak.tts.engine.misaki.AndroidG2pResources(target))
    }

    private fun fixtures() =
        JsonParser
            .parseString(
                InstrumentationRegistry
                    .getInstrumentation()
                    .context.assets
                    .open("misaki_fixtures/ja_kanji_bridge_fixtures.json")
                    .bufferedReader()
                    .use { it.readText() },
            ).asJsonObject

    private fun extractedDicDir() = java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "open_jtalk_dic")

    /**
     * kanji -> Open J Talk kana -> cutlet phonemes.
     */
    private fun bridge(input: String): Pair<String, String> {
        val reading = wrapper.textToKana(input)
        val phonemes =
            reading
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
                .joinToString(" ") { cutlet.phonemize(it) }
        return reading to phonemes
    }

    private companion object {
        /**
         * Size of the correctly compiled sys.dic (see app/src/main/assets/open_jtalk_dic/README.md).
         * The old, unusable dictionary was 84213287 bytes; this assertion fails loudly if a stale
         * extracted copy is ever reused.
         */
        const val EXPECTED_SYS_DIC_BYTES = 103073776L
    }

    @Test
    fun extractedDictionaryIsTheCompiledOpenJtalkOne() {
        val sysDic = java.io.File(extractedDicDir(), "sys.dic")
        assertEquals("extracted sys.dic must be the compiled Open J Talk dictionary", EXPECTED_SYS_DIC_BYTES, sysDic.length())
        assertTrue("dictionary revision marker must be written", java.io.File(extractedDicDir(), ".revision").exists())
    }

    @Test
    fun staleExtractedDictionaryIsReplaced() {
        val dir = extractedDicDir()
        val marker = java.io.File(dir, ".revision")
        assertTrue("revision marker should exist after init", marker.exists())

        // Simulate a dictionary left behind by a previous app version: no revision marker.
        // AssetUtils.copyAsset skips existing files, so only the revision check can force a
        // re-extract; if that regresses, this test catches it (the old dict cannot read kanji).
        assertTrue(marker.delete())

        val fresh = OpenJtalkWrapper()
        assertTrue(
            "re-initialize should replace the stale dictionary",
            fresh.initializeSafe(InstrumentationRegistry.getInstrumentation().targetContext),
        )
        assertEquals(EXPECTED_SYS_DIC_BYTES, java.io.File(dir, "sys.dic").length())
        assertTrue("revision marker must be rewritten", marker.exists())
    }

    @Test
    fun kanjiTextIsReadAsKanaThenPhonemizedByCutlet() {
        val failures = StringBuilder()
        var count = 0
        for (element in fixtures().getAsJsonArray("cases")) {
            val entry = element.asJsonObject
            val input = entry.get("input").asString
            val expectedReading = entry.get("reading").asString
            val expectedPhonemes = entry.get("phonemes").asString
            val (reading, phonemes) = bridge(input)
            Log.i("BRIDGE", "input=$input reading=[$reading] phonemes=[$phonemes]")
            if (reading != expectedReading || phonemes != expectedPhonemes) {
                failures
                    .append("\n  ")
                    .append(input)
                    .append(": reading=<")
                    .append(reading)
                    .append("> expected=<")
                    .append(expectedReading)
                    .append("> phonemes=<")
                    .append(phonemes)
                    .append("> expected=<")
                    .append(expectedPhonemes)
                    .append(">")
            }
            count++
        }
        assertTrue("expected >=5 bridge cases, parsed $count", count >= 5)
        assertEquals("kanji bridge failures:$failures", 0, failures.length)
    }

    @Test
    fun knownLexicalDivergenceIsPinned() {
        val entry = fixtures().getAsJsonArray("knownDivergent")[0].asJsonObject
        val input = entry.get("input").asString
        val upstream = entry.get("phonemes").asString
        val (reading, phonemes) = bridge(input)

        assertEquals("Open J Talk reading for $input", entry.get("reading").asString, reading)
        // See JaKanjiBridgeTest.knownLexicalDivergenceIsPinned: naist-jdic ニホンゴ vs unidic ɲiʔpoŋɡo.
        assertNotEquals("bridge must diverge from unidic-based cutlet for $input", upstream, phonemes)
        assertEquals("bridge phonemes for $input", "\u0272\u0069\u0068\u006F\u014B\u0261\u006F", phonemes)
    }

    @Test
    fun kanjiProducesLabelsSoThePathNoLongerFallsThroughToEspeak() {
        // Phonemizer's OpenJTalk branch keys off g2p() being non-empty; empty labels meant a silent
        // fall-through to eSpeak for every kanji input.
        assertTrue("g2p(世界) should be non-empty", wrapper.g2p("世界").isNotEmpty())
    }
}
