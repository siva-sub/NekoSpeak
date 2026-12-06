package com.nekospeak.tts.engine.misaki

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Parity for the English port against upstream misaki executed by the live oracle.
 *
 * The deliverable under test is the spaCy POS tagger: upstream `misaki/en.py` loads
 * `en_core_web_sm` with `enable=['tok2vec','tagger']` and consumes `token.tag_`. The port
 * shipped a regex `guessTag` heuristic, which is systematically wrong for heteronyms whose
 * stress/vowel come from POS:
 *
 *     I read the book -> read = VBD -> ɹˈɛd        He will read it -> read = VB -> ɹˈid
 *     object VBP -> əbʤˈɛkt  vs NN -> ˈɑbʤəkt      record VB -> ɹəkˈɔɹd vs NN -> ɹˈɛkɚd
 *
 * Fixtures (all produced by executing upstream, never hand-typed):
 *   app/src/test/resources/g2p/en_fixtures.json       sentences + spaCy tags + phonemes
 *   app/src/test/resources/g2p/en_pos_hash_fixtures.json  raw hash vectors for the two primitives
 * Model: app/src/main/assets/misaki/pos/en_pos_{tagger.bin,meta.json}
 *
 * Runner: scripts/g2p/gen_en_fixtures.py + scripts/g2p/export_en_pos_model.py (oracle312).
 */
class EnPosParityTest {
    private data class Fixture(
        val text: String,
        val tags: List<List<String>>,
        val phonemes: String,
    )

    private lateinit var g2p: G2P
    private lateinit var tagger: PosTagger
    private lateinit var fixtures: List<Fixture>

    private fun locateAsset(relative: String): File? =
        listOf("src/main/assets/$relative", "app/src/main/assets/$relative")
            .map { File(it) }
            .firstOrNull { it.exists() }

    private fun readTestResource(name: String): String {
        val stream = javaClass.classLoader?.getResourceAsStream("g2p/$name")
        if (stream != null) return stream.bufferedReader().use { it.readText() }
        val file = File("src/test/resources/g2p/$name")
        assumeTrue("fixture $name missing - run scripts/g2p/gen_en_fixtures.py", file.exists())
        return file.readText()
    }

    @Before
    fun setUp() {
        val gold = locateAsset("misaki/data/us_gold.json")
        val silver = locateAsset("misaki/data/us_silver.json")
        val bin = locateAsset("misaki/pos/en_pos_tagger.bin")
        val meta = locateAsset("misaki/pos/en_pos_meta.json")
        assumeTrue(
            "generated en POS model/assets missing - run scripts/g2p/export_en_pos_model.py",
            gold != null && silver != null && bin != null && meta != null,
        )

        val lexicon = Lexicon(null, british = false)
        lexicon.loadFromFiles(gold!!, silver!!)
        tagger = PosTagger.loadFromFiles(bin!!, meta!!)!!
        g2p = G2P(lexicon, fallback = null, unk = "", posTagger = tagger)

        val type = object : TypeToken<List<Fixture>>() {}.type
        fixtures = Gson().fromJson(readTestResource("en_fixtures.json"), type)
    }

    /** Reconstruct the tagger's token view from the fixture's (text, tag) pairs. */
    private fun tagTokens(fx: Fixture): List<PosTagger.TagToken> {
        var idx = 0
        return fx.tags.map { pair ->
            val text = pair[0]
            var start = idx
            while (start < fx.text.length && fx.text[start].isWhitespace()) start++
            assertTrue("token '$text' not found in '${fx.text}'", fx.text.startsWith(text, start))
            val end = start + text.length
            idx = end
            PosTagger.TagToken(text, end < fx.text.length && fx.text[end].isWhitespace())
        }
    }

    @Test
    fun fixturesAreTheFullUpstreamCorpus() {
        assertEquals("upstream sentences", 29, fixtures.size)
        assertTrue("every fixture carries upstream tags", fixtures.all { it.tags.isNotEmpty() })
    }

    @Test
    fun posTagsMatchUpstreamSpaCyTagger() {
        fixtures.forEach { fx ->
            val expected = fx.tags.map { it[1] }
            val actual = tagger.tag(tagTokens(fx))
            assertEquals("tags for '${fx.text}'", expected, actual)
        }
    }

    @Test
    fun phonemesMatchUpstreamForPosAmbiguousSentences() {
        val mismatches =
            fixtures.mapNotNull { fx ->
                val actual = g2p.phonemize(fx.text, OutputMode.KOKORO)
                if (actual == fx.phonemes) {
                    null
                } else {
                    "  '${fx.text}'\n    expected: ${fx.phonemes}\n    actual  : $actual"
                }
            }
        assertTrue(
            "phoneme mismatches (${mismatches.size}/${fixtures.size}):\n" + mismatches.joinToString("\n"),
            mismatches.isEmpty(),
        )
    }

    @Test
    fun heteronymStressDependsOnPos() {
        // The whole point: identical spelling, POS-determined stress/vowel.
        fun phonemes(text: String) = g2p.phonemize(text, OutputMode.KOKORO)
        assertEquals("I read (VBD) ...", "ˌI ɹˈɛd ðə bˈʊk jˈɛstəɹdˌA.", phonemes("I read the book yesterday."))
        assertEquals("will read (VB)", "hˌi wɪl ɹˈid ɪt əɡˈɛn.", phonemes("He will read it again."))
        assertEquals("record VB vs NN", "plˈiz ɹəkˈɔɹd ðə ɹˈɛkəɹd.", phonemes("Please record the record."))
    }

    @Test
    fun missingModelFallsBackToGuessTagWithoutFailing() {
        val lexicon = Lexicon(null, british = false)
        val gold = locateAsset("misaki/data/us_gold.json")!!
        val silver = locateAsset("misaki/data/us_silver.json")!!
        lexicon.loadFromFiles(gold, silver)

        val noTagger = G2P(lexicon, fallback = null, unk = "")
        fixtures.forEach { fx ->
            val out = noTagger.phonemize(fx.text, OutputMode.KOKORO)
            assertNotNull("fallback output for '${fx.text}'", out)
            assertTrue("fallback output non-empty for '${fx.text}'", out.isNotEmpty())
        }
        // With no POS model the heteronym is mis-stressed, proving the tagger is load-bearing.
        val record = fixtures.first { it.text == "Please record the record." }
        assertFalse(
            "guessTag should not reproduce the POS-dependent reading of 'record'",
            noTagger.phonemize(record.text, OutputMode.KOKORO) == record.phonemes,
        )
    }
}
