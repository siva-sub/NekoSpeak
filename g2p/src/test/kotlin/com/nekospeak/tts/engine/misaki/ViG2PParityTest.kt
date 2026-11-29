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
 * Parity for the Vietnamese port against upstream `misaki.vi.VIG2P` executed by the
 * live oracle (`scripts/g2p/gen_vi_fixtures.py`, misaki @ fba12365 + real
 * underthesea/regex_tokenize + the `vietnam_number` package).
 *
 * The fixtures are the EXACT strings `VIG2P(text)[0]` returns, generated with
 * `enable_en_g2p=False` so the expectations depend only on `vi.py` + `vi_cleaner/` +
 * the tokenizer. The Kotlin port is therefore built with `enG2P = null`.
 *
 * The corpus exercises both the syllable converter (onsets, nuclei, off/on-glides,
 * triphthongs, codas, six tones, velar fronting, labialized allophony) and the whole
 * `vi_cleaner/` pipeline (abbreviations, acronyms, roman numerals, dates, times,
 * measurements, currency, phone/range/multiply/ordinal numbers, letter names,
 * punctuation and custom phoneme links).
 */
class ViG2PParityTest {
    private data class Case(
        val input: String,
        val expected: String,
    )

    private lateinit var g2p: ViG2P
    private lateinit var cleaner: ViCleaner
    private var cases: List<Case> = emptyList()
    private var cleanerCases: List<Map<String, String>> = emptyList()

    private fun locateAsset(relative: String): File? =
        listOf("src/main/assets/$relative", "app/src/main/assets/$relative")
            .map { File(it) }
            .firstOrNull { it.exists() }

    private inline fun <reified T> loadResource(name: String): T {
        val stream =
            javaClass.getResourceAsStream(name)
                ?: error("missing test resource $name - run scripts/g2p/gen_vi_fixtures.py")
        return Gson().fromJson(stream.bufferedReader().readText(), object : TypeToken<T>() {}.type)
    }

    @Before
    fun setUp() {
        val dir = locateAsset("misaki/vi")
        assumeTrue(
            "generated vi assets missing - run scripts/g2p/gen_vi_fixtures.py",
            dir != null,
        )
        val data = ViData.fromDirectory(dir!!)
        g2p = ViG2P(data, enG2P = null)
        cleaner = ViCleaner(data)
        cases = loadResource("/g2p/vi_fixtures.json")
        cleanerCases = loadResource("/g2p/vi_cleaner_fixtures.json")
    }

    @Test
    fun fixtureCorpusIsLoaded() {
        assertTrue("expected a non-trivial corpus, got ${cases.size}", cases.size >= 100)
        assertEquals(cases.size, cleanerCases.size)
    }

    @Test
    fun phonemesMatchUpstream() {
        val failures = mutableListOf<String>()
        for (case in cases) {
            val actual = g2p.phonemize(case.input)
            if (actual != case.expected) {
                failures += "input=${case.input}\n  expected=${case.expected}\n  actual  =$actual"
            }
        }
        assertEquals(
            "VIG2P parity divergences:\n" + failures.joinToString("\n"),
            emptyList<String>(),
            failures,
        )
    }

    @Test
    fun cleanerMatchesUpstream() {
        val failures = mutableListOf<String>()
        for (case in cleanerCases) {
            val input = case.getValue("input")
            val actual = cleaner.cleanText(input)
            if (actual != case.getValue("cleaned")) {
                failures += "input=$input\n  expected=${case.getValue("cleaned")}\n  actual  =$actual"
            }
        }
        assertEquals(
            "ViCleaner parity divergences:\n" + failures.joinToString("\n"),
            emptyList<String>(),
            failures,
        )
    }
}
