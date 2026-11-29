package com.nekospeak.tts.engine.misaki

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * EXHAUSTIVE parity tests for [EspeakG2pMapping] — generated from upstream.
 *
 * Ground truth: `hexgrad/misaki` `misaki/espeak.py` EXECUTED with an identity
 * eSpeak backend, so every expectation below is byte-for-byte what upstream's
 * real code produces for the same raw phoneme input (NOT hand-transcribed).
 * Every table entry plus tricky chains is covered — a single wrong mapping
 * entry changes the phoneme stream and therefore the sound.
 */
class EspeakG2pMappingTest {
    @Test fun preservedPunctuationNeverSplitsAccentOrNumbersIntoExtraVoiceQueries() {
        val spans = mutableListOf<String>()
        val output = EspeakG2pMapping.withClausePunctuation("Hola, ¿cómo? 3,14 a las 12:30!") {
            spans += it
            "<$it>"
        }
        assertEquals(listOf("Hola", "cómo", "3,14 a las 12:30"), spans)
        assertEquals("<Hola>, ¿<cómo>? <3,14 a las 12:30>!", output)
    }

    private val enUs: List<Pair<String, String>> =
        listOf(
            Pair("", ""),
            Pair("\\u0303", "\\u0303"),
            Pair("a^b", "ab"),
            Pair("a^ɪ", "I"),
            Pair("a^ʊ", "W"),
            Pair("d^ʒ", "ʤ"),
            Pair("e", "A"),
            Pair("e^ə", "Aə"),
            Pair("e^ɪ", "A"),
            Pair("hə\u02c8loʊ", "hə\u02c8lɔʊ"),
            Pair("iə", "iə"),
            Pair("l\u0329", "ᵊl"),
            Pair("o^ʊ", "O"),
            Pair("r", "ɹ"),
            Pair("t^ʃ", "ʧ"),
            Pair("x", "k"),
            Pair("ç", "k"),
            Pair("ɐ", "ə"),
            Pair("ɔ^ɪ", "Y"),
            Pair("ə^l", "ᵊl"),
            Pair("ə^ʊ", "əʊ"),
            Pair("ɚ", "əɹ"),
            Pair("ɜː", "ɜɹ"),
            Pair("ɜːɹ", "ɜɹ"),
            Pair("ɪə", "iə"),
            Pair("ɬ", "l"),
            Pair("ʔ", "t"),
            Pair("ʔn", "tn"),
            Pair("ʔn\\u0329", "tn\\u0329"),
            Pair("ʔ\u02ccn\\u0329", "t\u02ccn\\u0329"),
            Pair("ʔ\u02ccn\u0329", "tn"),
            Pair("ʲ", ""),
            Pair("ʲo", "jɔ"),
            Pair("ʲə", "jə"),
        )

    private val enGb: List<Pair<String, String>> =
        listOf(
            Pair("", ""),
            Pair("\\u0303", "\\u0303"),
            Pair("a^b", "ab"),
            Pair("a^ɪ", "I"),
            Pair("a^ʊ", "W"),
            Pair("d^ʒ", "ʤ"),
            Pair("e", "A"),
            Pair("e^ə", "Aə"),
            Pair("e^ɪ", "A"),
            Pair("hə\u02c8loʊ", "hə\u02c8lɔʊ"),
            Pair("iə", "ɪə"),
            Pair("l\u0329", "ᵊl"),
            Pair("o^ʊ", "ɔʊ"),
            Pair("r", "ɹ"),
            Pair("t^ʃ", "ʧ"),
            Pair("x", "k"),
            Pair("ç", "k"),
            Pair("ɐ", "ə"),
            Pair("ɔ^ɪ", "Y"),
            Pair("ə^l", "ᵊl"),
            Pair("ə^ʊ", "Q"),
            Pair("ɚ", "əɹ"),
            Pair("ɜː", "ɜː"),
            Pair("ɜːɹ", "ɜːɹ"),
            Pair("ɪə", "ɪə"),
            Pair("ɬ", "l"),
            Pair("ʔ", "t"),
            Pair("ʔn", "tn"),
            Pair("ʔn\\u0329", "tn\\u0329"),
            Pair("ʔ\u02ccn\\u0329", "t\u02ccn\\u0329"),
            Pair("ʔ\u02ccn\u0329", "tn"),
            Pair("ʲ", ""),
            Pair("ʲo", "jɔ"),
            Pair("ʲə", "jə"),
        )

    private val generic: List<Pair<String, String>> =
        listOf(
            Pair("", ""),
            Pair("a-b", "ab"),
            Pair("a^b", "ab"),
            Pair("a^ɪ", "I"),
            Pair("a^ʊ", "W"),
            Pair("bɔ\u0303n", "bɔ\u0303n"),
            Pair("d^z", "ʣ"),
            Pair("d^ʒ", "ʤ"),
            Pair("e^ɪ", "A"),
            Pair("o^ʊ", "O"),
            Pair("o\u0303", "o\u0303"),
            Pair("s^s", "S"),
            Pair("t^s", "ʦ"),
            Pair("t^ʃ", "ʧ"),
            Pair("u\u0303", "u\u0303"),
            Pair("œ\u0303", "œ\u0303"),
            Pair("ɐ\u0303", "ɐ\u0303"),
            Pair("ɑ\u0303", "ɑ\u0303"),
            Pair("ɔ^ɪ", "Y"),
            Pair("ɔ\u0303", "ɔ\u0303"),
            Pair("ə^ʊ", "Q"),
            Pair("ɛ\u0303", "ɛ\u0303"),
            Pair("ʊ\u0303", "ʊ\u0303"),
        )

    private val genericV2: List<Pair<String, String>> =
        listOf(
            Pair("", ""),
            Pair("a-b", "a-b"),
            Pair("a^b", "ab"),
            Pair("a^ɪ", "I"),
            Pair("a^ʊ", "W"),
            Pair("bɔ\u0303n", "bCn"),
            Pair("d^z", "ʣ"),
            Pair("d^ʒ", "ʤ"),
            Pair("e^ɪ", "A"),
            Pair("o^ʊ", "O"),
            Pair("o\u0303", "X"),
            Pair("s^s", "S"),
            Pair("t^s", "ʦ"),
            Pair("t^ʃ", "ʧ"),
            Pair("u\u0303", "U"),
            Pair("œ\u0303", "B"),
            Pair("ɐ\u0303", "Z"),
            Pair("ɑ\u0303", "D"),
            Pair("ɔ^ɪ", "Y"),
            Pair("ɔ\u0303", "C"),
            Pair("ə^ʊ", "Q"),
            Pair("ɛ\u0303", "E"),
            Pair("ʊ\u0303", "V"),
        )

    @Test
    fun englishUsMatchesUpstreamByteForByte() {
        for (case in enUs) {
            assertEquals("en-us: " + case.first, case.second, EspeakG2pMapping.english(case.first, british = false))
        }
    }

    @Test
    fun englishGbMatchesUpstreamByteForByte() {
        for (case in enGb) {
            assertEquals("en-gb: " + case.first, case.second, EspeakG2pMapping.english(case.first, british = true))
        }
    }

    @Test
    fun genericMatchesUpstreamByteForByte() {
        for (case in generic) {
            assertEquals("generic: " + case.first, case.second, EspeakG2pMapping.generic(case.first))
        }
    }

    @Test
    fun genericV2MatchesUpstreamByteForByte() {
        for (case in genericV2) {
            assertEquals("generic v2: " + case.first, case.second, EspeakG2pMapping.generic(case.first, version2 = true))
        }
    }

    // Spot pins for behaviours most likely to regress silently.

    @Test
    fun britishDoubleCheck() {
        // 'e'→'A' fires before the GB 'e^ə' rule can — upstream yields "Aə" BOTH dialects.
        assertEquals("Aə", EspeakG2pMapping.english("e^ə", british = true))
        assertEquals("Aə", EspeakG2pMapping.english("e^ə", british = false))
    }

    @Test
    fun dialectOnlyDiffersWhereUpstreamDoes() {
        assertEquals("ɜɹ", EspeakG2pMapping.english("ɜː", british = false))
        assertEquals("ɜː", EspeakG2pMapping.english("ɜː", british = true))
    }

    @Test
    fun nasalVowelsOnlyMapInV2() {
        assertEquals("ɔ̃", EspeakG2pMapping.generic("ɔ̃"))
        assertEquals("C", EspeakG2pMapping.generic("ɔ̃", version2 = true))
    }

    @Test
    fun hyphenStrippedOnlyInLegacy() {
        assertEquals("ab", EspeakG2pMapping.generic("a-b"))
        assertEquals("a-b", EspeakG2pMapping.generic("a-b", version2 = true))
    }

    @Test
    fun emptyStaysEmpty() {
        assertEquals("", EspeakG2pMapping.english("", british = true))
        assertEquals("", EspeakG2pMapping.generic(""))
    }
}
