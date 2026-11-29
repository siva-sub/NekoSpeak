package com.nekospeak.tts.engine

import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for Phonemizer lazy initialization.
 * 
 * Note: These are unit tests that verify lazy initialization behavior.
 * Actual engine functionality tests require Android context and are in androidTest.
 */
class PhonemizerTest {

    /**
     * Test that language detection component exists and works.
     */
    @Test
    fun testLanguageDetectorCanBeInstantiated() {
        val detector = LanguageDetector()
        assertNotNull("LanguageDetector should instantiate", detector)
    }

    /**
     * Test basic language detection for different scripts.
     */
    @Test
    fun testLanguageDetectorDetectsJapaneseKana() {
        val detector = LanguageDetector()
        val lang = detector.detectLanguage("こんにちは")
        assertEquals("Hiragana should be detected as Japanese", "ja", lang)
    }

    @Test
    fun testLanguageDetectorDetectsKorean() {
        val detector = LanguageDetector()
        val lang = detector.detectLanguage("안녕하세요")
        assertEquals("Hangul should be detected as Korean", "ko", lang)
    }

    @Test
    fun testLanguageDetectorDetectsHebrew() {
        val detector = LanguageDetector()
        val lang = detector.detectLanguage("שלום")
        assertEquals("Hebrew script should be detected as Hebrew", "he", lang)
    }

    @Test
    fun testLanguageDetectorDetectsLatinAsEnglish() {
        val detector = LanguageDetector()
        val lang = detector.detectLanguage("hello world")
        assertEquals("Latin script should default to English", "en", lang)
    }

    @Test
    fun testLanguageDetectorDetectsHanAsChinese() {
        val detector = LanguageDetector()
        val lang = detector.detectLanguage("你好")
        assertEquals("Han-only should default to Chinese", "zh", lang)
    }

    @Test
    fun testLanguageDetectorDetectsHanWithKanaAsJapanese() {
        val detector = LanguageDetector()
        // Kanji mixed with hiragana should be detected as Japanese
        val lang = detector.detectLanguage("日本語です")
        assertEquals("Han with hiragana should be Japanese", "ja", lang)
    }

    /**
     * Test segment-by-language functionality.
     */
    @Test
    fun testSegmentByLanguageMixedText() {
        val detector = LanguageDetector()
        val segments = detector.segmentByLanguage("Hello こんにちは 안녕")
        
        assertTrue("Should have multiple segments for mixed text", segments.size >= 2)
        
        // Find segments
        val englishSegment = segments.find { it.second.trim() == "Hello" }
        val japaneseSegment = segments.find { it.second.contains("こんにちは") }
        val koreanSegment = segments.find { it.second.contains("안녕") }
        
        assertNotNull("Should find English segment", englishSegment)
        assertEquals("English segment language", "en", englishSegment?.first)
        
        assertNotNull("Should find Japanese segment", japaneseSegment)
        assertEquals("Japanese segment language", "ja", japaneseSegment?.first)
        
        assertNotNull("Should find Korean segment", koreanSegment)
        assertEquals("Korean segment language", "ko", koreanSegment?.first)
    }

    @Test
    fun testSegmentByLanguageSingleLanguage() {
        val detector = LanguageDetector()
        val segments = detector.segmentByLanguage("hello world")
        
        assertTrue("Single language text should produce at least one segment", segments.isNotEmpty())
    }

    @Test
    fun testSegmentByLanguageEmptyText() {
        val detector = LanguageDetector()
        val segments = detector.segmentByLanguage("")
        
        assertTrue("Empty text should produce empty list", segments.isEmpty())
    }

    @Test
    fun testSegmentByLanguageWhitespace() {
        val detector = LanguageDetector()
        val segments = detector.segmentByLanguage("   ")
        
        assertTrue("Whitespace-only text should produce empty list", segments.isEmpty())
    }
}