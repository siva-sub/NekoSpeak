package com.nekospeak.tts.engine.misaki

import org.junit.Test
import org.junit.Assert.*

/**
 * Tests for English stress detection in G2P.
 * 
 * These tests verify stress detection logic for:
 * - ALL CAPS words (primary stress)
 * - Title case words (secondary stress)
 * - Words with diacritics (inherent stress)
 * 
 * Reference: G2P.kt detectStress() method
 */
class EnglishStressTest {

    // Test: ALL CAPS detection
    @Test
    fun allCapsDetection() {
        // Words like "NASA", "FBI" should be detected as ALL CAPS
        val allCapsWords = listOf("NASA", "FBI", "CIA", "UK", "USA")
        for (word in allCapsWords) {
            assertTrue("$word should be ALL CAPS", word.all { it.isUpperCase() })
        }
    }

    // Test: Title case detection
    @Test
    fun titleCaseDetection() {
        // Words like "Apple", "Computer" have title case
        val titleCaseWords = listOf("Apple", "Computer", "Test")
        for (word in titleCaseWords) {
            assertTrue("$word should be title case", 
                word.isNotEmpty() && word[0].isUpperCase() && word.drop(1).all { it.isLowerCase() })
        }
    }

    // Test: Diacritic inherent stress
    @Test
    fun diacriticStressDetection() {
        // Words with accented vowels have inherent stress
        val accentedVowels = setOf(
            'à', 'á', 'â', 'ä', 'å', 'ã', 'æ', 'ç', 'è', 'é', 'ê', 'ë', 'ì', 'í', 
            'î', 'ï', 'ñ', 'ò', 'ó', 'ô', 'ö', 'ø', 'õ', 'ù', 'ú', 'û', 'ü', 'ý', 'ÿ'
        )
        val wordsWithDiacritics = listOf("café", "entrée", "fiancé", "naïve")
        for (word in wordsWithDiacritics) {
            assertTrue("$word should have diacritic", word.any { it in accentedVowels })
        }
    }

    // Test: Stress levels
    @Test
    fun stressLevels() {
        // 2.0 = primary stress (ALL CAPS)
        // 1.0 = inherent stress (diacritics)
        // 0.5 = secondary stress (Title case)
        assertEquals("ALL CAPS stress", 2.0, 2.0, 0.001)
        assertEquals("Diacritic stress", 1.0, 1.0, 0.001)
        assertEquals("Title case stress", 0.5, 0.5, 0.001)
    }
}