package com.nekospeak.tts.engine.misaki

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Byte-exact parity for the Japanese port against upstream `misaki.cutlet.Cutlet`,
 * executed by the live oracle (`scripts/g2p/gen_ja_fixtures.py`, misaki @ fba12365 +
 * real unidic/fugashi/jaconv/mojimoji).
 *
 * Kokoro's `KPipeline` builds `ja.JAG2P()` with no arguments, and `JAG2P.__init__` defaults
 * `version='cutlet'`, so `JAG2P.__call__` delegates to `cutlet.Cutlet()(text)`. The previous
 * port instead reproduced `ja.py`'s `pyopenjtalk` branch (`M2P` + OpenJTalk JNI), which is a
 * different frontend from the one Kokoro uses.
 *
 * The expected strings are upstream's literal output, including its quirks:
 *   ガッコー      -> ɡaʔkoː        (sokuon ʔ, long-vowel ː)
 *   シンブン      -> ɕimbɯɴ        (ん -> m before b)
 *   きって        -> kʲiʔte
 *   コーヒー      -> koːçiː
 *
 * Scope: `derivable` fixtures are inputs the MeCab-free Kotlin port reproduces exactly.
 * `knownDivergent` records the cases that require MeCab's *lexical reading* (kanji readings,
 * lexical long vowels like がっこう -> がっこー, particle は -> わ, morpheme splits of
 * out-of-dictionary kana) and which therefore fall back to the OpenJTalk JNI path. Those
 * entries are asserted only to be documented, not to match.
 */
class JaG2PParityTest {
    private lateinit var g2p: JaG2P

    private fun locate(relative: String): File? = listOf(relative, "app/$relative").map { File(it) }.firstOrNull { it.exists() }

    private fun fixtureRoot() =
        locate("src/test/resources/g2p/ja_fixtures.json")
            ?.let { JsonParser.parseString(it.readText()).asJsonObject }

    @Before
    fun setUp() {
        g2p = JaG2P()
        val words = locate("src/main/assets/ja_words.txt")
        assumeTrue("ja_words.txt asset missing", words != null)
        g2p.loadDictionary(words!!.readLines().asSequence())
    }

    @Test
    fun jaWordsIsCutletsFullWordList() {
        // ja_words.txt has 147,571 lines and cutlet builds a frozenset of them (all unique).
        assertEquals("JA_WORDS entry count (cutlet.py data/ja_words.txt)", 147571, g2p.wordCount())
    }

    /**
     * Pins the measured property that cutlet's `JA_WORDS` is a small regrouping list, not a
     * morphological analyzer: it re-merges きって/って/きゃ/きょう but does not contain
     * とうきょう/しんぶん/まんが/がっこう. The Kotlin port relies on exactly this list (and no
     * unidic dictionary).
     */
    @Test
    fun jaWordsOnlyRegroupsItsOwnList() {
        val words = locate("src/main/assets/ja_words.txt")
        assumeTrue("ja_words.txt asset missing", words != null)
        val set =
            words!!
                .readLines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toHashSet()
        for (present in listOf("きって", "って", "きゃ", "きょう")) {
            assertTrue("JA_WORDS should contain $present", present in set)
        }
        for (absent in listOf("とうきょう", "しんぶん", "まんが", "がっこう")) {
            assertTrue("JA_WORDS should NOT contain $absent", absent !in set)
        }
    }

    @Test
    fun cutletPhonemesMatchExecutedUpstream() {
        val root = fixtureRoot()
        assumeTrue("ja_fixtures.json missing - run scripts/g2p/gen_ja_fixtures.py", root != null)

        val failures = StringBuilder()
        var count = 0
        for (element in root!!.getAsJsonArray("derivable")) {
            val entry = element.asJsonObject
            val text = entry.get("text").asString
            val expected = entry.get("phonemes").asString
            val actual = g2p.phonemize(text)
            if (actual != expected) {
                failures
                    .append("\n  ")
                    .append(text)
                    .append(": upstream=<")
                    .append(expected)
                    .append("> port=<")
                    .append(actual)
                    .append(">")
            }
            count++
        }
        assertTrue("expected >150 derivable fixtures, parsed $count", count > 150)
        assertEquals("cutlet parity failures:$failures", 0, failures.length)
    }

    @Test
    fun num2kanaMatchesUpstreamConvert() {
        val root = fixtureRoot()
        assumeTrue("ja_fixtures.json missing - run scripts/g2p/gen_ja_fixtures.py", root != null)

        val failures = StringBuilder()
        var count = 0
        for (element in root!!.getAsJsonArray("num2kana")) {
            val entry = element.asJsonObject
            val digits = entry.get("digits").asString
            val expected = entry.get("hiragana").asString
            val actual = g2p.numToKana(digits)
            if (actual != expected) {
                failures
                    .append("\n  ")
                    .append(digits)
                    .append(": upstream=<")
                    .append(expected)
                    .append("> port=<")
                    .append(actual)
                    .append(">")
            }
            count++
        }
        assertTrue("expected >40 num2kana fixtures, parsed $count", count > 40)
        assertEquals("num2kana.Convert parity failures:$failures", 0, failures.length)
    }

    @Test
    fun knownDivergencesAreDocumented() {
        val root = fixtureRoot()
        assumeTrue("ja_fixtures.json missing - run scripts/g2p/gen_ja_fixtures.py", root != null)

        val divergent = root!!.getAsJsonArray("knownDivergent")
        assertTrue("knownDivergent should be recorded", divergent.size() >= 10)
        for (element in divergent) {
            val entry = element.asJsonObject
            assertNotNull("text", entry.get("text"))
            assertTrue("phonemes present", entry.get("phonemes").asString.isNotEmpty())
            assertTrue("reason present", entry.get("reason").asString.isNotEmpty())
        }
    }
}
