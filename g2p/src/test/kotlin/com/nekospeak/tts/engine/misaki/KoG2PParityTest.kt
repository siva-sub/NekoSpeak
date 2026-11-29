package com.nekospeak.tts.engine.misaki

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Byte-exact parity for the Korean port against upstream `misaki.ko` (which is `misaki/g2pkc/`).
 *
 * Expectations come from `scripts/g2p/gen_ko_fixtures.py`, run in the Python 3.12 oracle with
 * `mecab-ko` installed and the pinned misaki @ fba1236595f2d2bf21d414ba6e57d25256afada3. The
 * recorded strings are DECOMPOSED JAMO (NFD) - that is what upstream returns, because misaki
 * calls `g2pk(text)` with `to_syl=False`.
 *
 * The Kotlin side loads the vendored g2pkc assets plus the full-cmudict `cmudict.tsv`; loading
 * the real files (rather than hardcoding) means a stale/missing table fails loudly.
 *
 * `annotate` is the one deliberate deviation (no MeCab-ko on Android). Its residual divergence
 * class is pinned in [documentedAnnotateDivergence].
 */
class KoG2PParityTest {
    private data class Case(
        val text: String,
        val phonemes: String,
    )

    private lateinit var g2p: KoG2P

    private fun locateAsset(relative: String): File? =
        listOf("src/main/assets/$relative", "app/src/main/assets/$relative")
            .map { File(it) }
            .firstOrNull { it.exists() }

    @Before
    fun setUp() {
        val idioms = locateAsset("misaki/g2pkc/idioms.txt")
        val cmu = locateAsset("misaki/g2pkc/cmudict.tsv")
        assumeTrue(
            "g2pkc assets missing - run scripts/g2p/gen_ko_cmudict.py for cmudict.tsv",
            idioms != null && cmu != null,
        )
        g2p = KoG2P()
        g2p.loadIdioms(idioms!!.readLines().asSequence())
        g2p.loadCmu(cmu!!.readLines().asSequence())
    }

    private fun fixtures(): List<Case> {
        val stream =
            javaClass.classLoader.getResourceAsStream("g2p/ko_fixtures.json")
                ?: error("g2p/ko_fixtures.json not on the test classpath")
        val json = stream.bufferedReader().use { it.readText() }
        val type = object : TypeToken<List<Case>>() {}.type
        return Gson().fromJson(json, type)
    }

    @Test
    fun tablesAreTheFullUpstreamTables() {
        // Upstream: idioms.txt has 355 rules, parse_table() yields 401, and the non-descriptive
        // special.py path applies 37 rules (ye / vowel_ui are descriptive-only no-ops).
        assertEquals("idioms.txt rules", 355, g2p.idiomRuleCount)
        assertEquals("parse_table() rules", 401, g2p.tableRuleCount)
        assertEquals("special.py rules", 37, g2p.specialRuleCount)
        // Full NLTK cmudict restricted to [a-z]+ keys (english.py only looks up [A-Za-z]+ -> lower()).
        assertEquals("cmudict entries", 115533, g2p.cmuEntryCount)
        assertTrue(g2p.isLoaded)
    }

    @Test
    fun phonemesMatchUpstreamJamo() {
        val cases = fixtures()
        assertTrue("fixture set should be substantial", cases.size >= 150)
        val failures = mutableListOf<String>()
        for (case in cases) {
            val actual = g2p.phonemize(case.text)
            if (actual != case.phonemes) {
                failures.add(
                    "'${case.text}' expected=${case.phonemes.codePoints()} actual=${actual.codePoints()}",
                )
            }
        }
        assertTrue("KO parity mismatches:\n${failures.joinToString("\n")}", failures.isEmpty())
    }

    private fun String.codePoints(): String = (0 until length).joinToString(" ") { "U+%04X".format(this.codePointAt(it)) }

    /**
     * Pinned residual divergence: upstream's MeCab tags `밝기` as a single noun (NNG) so the
     * `/P` rule does not fire, while the rule-based annotate sees the verb stem `밝` + ending
     * `기` and applies `/P`. This is the documented cost of dropping MeCab, not a table bug.
     */
    @Test
    fun documentedAnnotateDivergence() {
        // Upstream (MeCab path) returns \u1107\u1161\u11a8\u1101\u1175 ("박끼") because MeCab
        // tags 밝기 as one noun. The rule-based annotate fires /P (밝 + 기) and produces
        // \u1107\u1161\u11af\u1101\u1175. Pinned here so the divergence is visible, not silent.
        assertEquals(
            "rule-based annotate output for 밝기 differs from upstream (MeCab NNG)",
            "\u1107\u1161\u11af\u1101\u1175",
            g2p.phonemize("밝기"),
        )
    }

    @Test
    fun blankInputIsEmpty() {
        assertEquals("", g2p.phonemize(""))
    }
}
