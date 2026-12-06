package com.nekospeak.tts.engine.misaki

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Pins the cutlet half of the Japanese kanji bridge: Open J Talk's kana for kanji text, fed
 * through the misaki cutlet port, reproduces upstream cutlet's phonemes.
 *
 * Kokoro's `j` voices use cutlet, NOT pyopenjtalk. Open J Talk is used here purely as the
 * kanji -> kana reader that replaces unidic (which cannot ship on Android). Upstream cutlet
 * reads `w.feature.pron or w.feature.kana` from MeCab/unidic; the bridge feeds Open J Talk's
 * per-node `pron` instead, so long-vowel/particle adjustments come from Open J Talk's NJD passes
 * and cutlet's own long-vowel rule (ー -> ː) still applies downstream.
 *
 * Fixture: scripts/g2p/gen_ja_kanji_bridge_fixtures.py (pyopenjtalk 0.4.1 for the Open J Talk
 * kana; misaki @ fba12365 `JAG2P(version='cutlet')` for the expected phonemes). The JNI half
 * (kanji -> kana) needs a device and is covered by OpenJtalkKanjiBridgeInstrumentedTest.
 */
class JaKanjiBridgeTest {
    private lateinit var cutlet: JaG2P

    private fun locate(relative: String): File? = listOf(relative, "app/$relative").map { File(it) }.firstOrNull { it.exists() }

    private fun fixtures() =
        locate("src/androidTest/assets/misaki_fixtures/ja_kanji_bridge_fixtures.json")
            ?.let { JsonParser.parseString(it.readText()).asJsonObject }

    @Before
    fun setUp() {
        cutlet = JaG2P()
        val words = locate("src/main/assets/ja_words.txt")
        assumeTrue("ja_words.txt asset missing", words != null)
        cutlet.loadDictionary(words!!.readLines().asSequence())
    }

    /** Bridge composition: each Open J Talk node phonemized by cutlet, joined by a space. */
    private fun bridgePhonemes(nodes: List<String>): String = nodes.joinToString(" ") { cutlet.phonemize(it) }

    @Test
    fun cutletReproducesUpstreamForOpenJtalkKana() {
        val root = fixtures()
        assumeTrue("bridge fixtures missing - run scripts/g2p/gen_ja_kanji_bridge_fixtures.py", root != null)

        val failures = StringBuilder()
        var count = 0
        for (element in root!!.getAsJsonArray("cases")) {
            val entry = element.asJsonObject
            val input = entry.get("input").asString
            val nodes = entry.getAsJsonArray("nodes").map { it.asString }
            val expected = entry.get("phonemes").asString
            val actual = bridgePhonemes(nodes)
            if (actual != expected) {
                failures
                    .append("\n  ")
                    .append(input)
                    .append(": upstream=<")
                    .append(expected)
                    .append("> bridge=<")
                    .append(actual)
                    .append(">")
            }
            count++
        }
        assertTrue("expected >=5 bridge cases, parsed $count", count >= 5)
        assertEquals("cutlet bridge parity failures:$failures", 0, failures.length)
    }

    @Test
    fun knownLexicalDivergenceIsPinned() {
        val root = fixtures()
        assumeTrue("bridge fixtures missing", root != null)

        val entry = root!!.getAsJsonArray("knownDivergent")[0].asJsonObject
        val input = entry.get("input").asString
        val nodes = entry.getAsJsonArray("nodes").map { it.asString }
        val upstream = entry.get("phonemes").asString
        val actual = bridgePhonemes(nodes)

        // naist-jdic reads 日本語 as ニホンゴ; unidic (what upstream cutlet consumes) lexicalizes it
        // as ɲiʔpoŋɡo. The bridge follows the Open J Talk reading, so this case genuinely cannot be
        // matched and is pinned, not hidden.
        assertNotEquals("bridge must diverge from unidic-based cutlet for $input", upstream, actual)
        assertEquals("bridge phonemes for $input", "\u0272\u0069\u0068\u006F\u014B\u0261\u006F", actual)
    }
}
