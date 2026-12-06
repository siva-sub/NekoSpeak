package com.nekospeak.tts.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [EspeakWrapper.cleanPhonemes].
 *
 * Verifies that eSpeak language-switch markers (which are metadata, not phonemes)
 * are stripped so they are not spoken aloud as literal words.
 *
 * Regression coverage for: https://github.com/siva-sub/NekoSpeak/issues/6
 * ("Piper voices announce Espeak's phoneme language changes")
 *
 * These tests call the pure companion-object function directly, so they do not
 * require the native `nekospeak` library to be loaded.
 */
class EspeakWrapperPhonemeCleanupTest {
    @Test
    fun stripsParenthesizedLanguageCodes() {
        // eSpeak emits markers like (en), (ru), (fr) on multilingual input.
        val cleaned = EspeakWrapper.cleanPhonemes("həlˈəʊ (ru) prʲɪvʲet (en) wɜːld")
        assertEquals(
            "Parenthesized language codes must be removed",
            "həlˈəʊ prʲɪvʲet wɜːld",
            cleaned,
        )
    }

    @Test
    fun stripsRegionQualifiedLanguageCodes() {
        // e.g. (en-us), (zh-yue) — note the longer second group
        val cleaned = EspeakWrapper.cleanPhonemes("ni hǎo (zh) shì jiè (en-us) test")
        assertEquals(
            "Region-qualified language codes must be removed",
            "ni hǎo shì jiè test",
            cleaned,
        )
    }

    @Test
    fun preservesStressEvenWhenPhonesResembleLanguageCodes() {
        // eSpeak/phonemizer language flags are parenthesized. A stress mark is not
        // metadata: stripping it plus two letters deletes real word endings.
        val phonemes = "ˈru ˈkosmos ˈen hello"
        assertEquals(phonemes, EspeakWrapper.cleanPhonemes(phonemes))
    }

    @Test
    fun preservesRussianStressedWordEnding() {
        // Executed upstream EspeakG2P(language="ru") for привет; also device-fixtured.
        val phonemes = "prʲivʲˈet"
        assertEquals(phonemes, EspeakWrapper.cleanPhonemes(phonemes))
    }

    @Test
    fun stripsLangAttributeMarkers() {
        val cleaned = EspeakWrapper.cleanPhonemes("lang:fr bonjour lang:en-us hello")
        assertEquals(
            "lang:xx attribute markers must be removed",
            "bonjour hello",
            cleaned,
        )
    }

    @Test
    fun collapsesExcessWhitespace() {
        val cleaned = EspeakWrapper.cleanPhonemes("(en)   hello   (ru)   world")
        assertEquals(
            "Multiple spaces left by removed markers must collapse to single spaces",
            "hello world",
            cleaned,
        )
    }

    @Test
    fun preservesNormalPhonemes() {
        val phonemes = "həlˈəʊ wɜːld ðɪs ɪz ə tɛst"
        val cleaned = EspeakWrapper.cleanPhonemes(phonemes)
        assertEquals(
            "Phonemes without markers must pass through unchanged",
            phonemes,
            cleaned,
        )
    }

    @Test
    fun returnsEmptyForMarkerOnlyInput() {
        val cleaned = EspeakWrapper.cleanPhonemes("(en) (ru) (fr)")
        assertTrue(
            "Input containing only markers must collapse to empty string, was: '$cleaned'",
            cleaned.isEmpty(),
        )
    }
}
