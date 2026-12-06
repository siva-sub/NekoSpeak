package com.nekospeak.tts.engine.misaki

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Byte-exact parity for the Hebrew port against upstream `misaki.he.HEG2P`.
 *
 * Fixtures were produced by EXECUTING upstream, not by reading its source:
 * `NEKOSPEAK_REPO=$PWD /tmp/oracle312/bin/python scripts/g2p/gen_he_fixtures.py`
 * which registers the installed PyPI **phonikud 0.4.1** as the `mishkal` module that
 * `misaki/he.py` imports (misaki @ fba12365), then calls `HEG2P()` on a corpus built from
 * phonikud's own phonemize/syllable test tables plus number/date/time/punctuation variants.
 *
 * The corpus deliberately includes the two upstream-degraded regimes:
 *  - undiacritized Hebrew (upstream emits e.g. "ʃˈlm" for "שלום"); and
 *  - geresh/sin/shin and beged-kefet hard cases from phonikud's `advanced.csv`.
 */
class HeG2PParityTest {
    private data class Case(
        val text: String,
        val phonemes: String,
    )

    private val phonemeSet: Set<String>
    private val cases: List<Case>

    init {
        val stream =
            javaClass.classLoader!!.getResourceAsStream("g2p/he_fixtures.json")
                ?: error("g2p/he_fixtures.json missing from test resources")
        val root = JsonParser.parseReader(stream.reader(Charsets.UTF_8)).asJsonObject

        phonemeSet =
            root
                .getAsJsonArray("phoneme_set")
                .map { it.asString }
                .toSet()

        cases =
            root.getAsJsonArray("cases").map { element ->
                val obj: JsonObject = element.asJsonObject
                Case(obj.get("text").asString, obj.get("phonemes").asString)
            }
    }

    @Test
    fun corpusIsSubstantial() {
        assertTrue("expected a large parity corpus, got ${cases.size}", cases.size >= 500)
    }

    /**
     * Regression for the one bug the temporary pre-port harness exposed while writing this port:
     * upstream's HE pattern classes also carry U+05AF (masora circle), which sits BELOW U+05B0 and
     * so is not covered by the `\u05b0-\u05ea` range. Dropping it split masora-marked words
     * mid-word and moved the predicted stress. This pins that class of input (the pre-port code
     * diverged on all 511 cases).
     */
    @Test
    fun masoraMarkedCasesMatchUpstream() {
        val g2p = HeG2P()
        val masora = cases.filter { it.text.contains('\u05AF') }
        assertTrue("expected masora-marked cases in the corpus, got ${masora.size}", masora.isNotEmpty())
        masora.forEach { assertEquals(it.text, it.phonemes, g2p.phonemize(it.text)) }
    }

    /** The model vocabulary must accept exactly the phoneme inventory upstream advertises. */
    @Test
    fun phonemeInventoryMatchesUpstream() {
        assertEquals(phonemeSet, HeG2P().getPhonemeSet())
    }

    /**
     * Guard the failure mode this repo has already paid for: characters that LOOK right but are
     * not the ones upstream emits (ɳ/ɻ vs ɹ, U+0319 vs U+0329, precomposed vs decomposed vowels).
     */
    @Test
    fun inventoryUsesTheExactUpstreamCodePoints() {
        val inventory = HeG2P().getPhonemeSet()
        // Present with the upstream code points (the modern schema + stress + affricates).
        for (phone in listOf("\u0261", "\u0281", "\u03C7", "\u0294", "\u02C8", "d\u0292", "t\u0283", "ts")) {
            assertTrue("missing upstream phoneme U+%04X".format(phone.codePointAt(0)), inventory.contains(phone))
        }
        // Not phonemes: the ASCII apostrophe (a stress look-alike) and '?'. The whole inventory is
        // also byte-compared against upstream in [phonemeInventoryMatchesUpstream].
        assertFalse("ASCII apostrophe must not be in the inventory", inventory.contains("'"))
        assertFalse("'?' must not be in the inventory", inventory.contains("?"))
    }

    @Test
    fun phonemizationMatchesUpstreamByteForByte() {
        val g2p = HeG2P()
        val mismatches =
            cases.mapNotNull { case ->
                val actual = g2p.phonemize(case.text)
                if (actual == case.phonemes) {
                    null
                } else {
                    "text=${case.text}\n  upstream=${case.phonemes}\n  kotlin  =$actual"
                }
            }
        assertEquals("${mismatches.size}/${cases.size} cases diverged:\n" + mismatches.joinToString("\n"), 0, mismatches.size)
    }
}
