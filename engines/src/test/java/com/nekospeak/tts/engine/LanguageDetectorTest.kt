package com.nekospeak.tts.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import java.lang.Character.UnicodeScript

/**
 * Unit tests for LanguageDetector script detection and language routing.
 */
class LanguageDetectorTest {
    
    private val detector = LanguageDetector()
    
    // ==================== Script Detection Tests ====================
    
    @Test
    fun testDetectScriptHiragana() {
        val result = detector.detectScript("こんにちは")
        assertEquals("Hiragana text should return HIRAGANA script", 
            UnicodeScript.HIRAGANA, result)
    }
    
    @Test
    fun testDetectScriptKatakana() {
        val result = detector.detectScript("カタカナ")
        assertEquals("Katakana text should return KATAKANA script", 
            UnicodeScript.KATAKANA, result)
    }
    
    @Test
    fun testDetectScriptHangul() {
        val result = detector.detectScript("안녕하세요")
        assertEquals("Hangul text should return HANGUL script", 
            UnicodeScript.HANGUL, result)
    }
    
    @Test
    fun testDetectScriptHebrew() {
        val result = detector.detectScript("שלום")
        assertEquals("Hebrew text should return HEBREW script", 
            UnicodeScript.HEBREW, result)
    }
    
    @Test
    fun testDetectScriptHanzi() {
        val result = detector.detectScript("你好世界")
        assertEquals("Hanzi text should return HAN script", 
            UnicodeScript.HAN, result)
    }
    
    @Test
    fun testDetectScriptLatin() {
        val result = detector.detectScript("hello")
        assertEquals("Latin text should return LATIN script", 
            UnicodeScript.LATIN, result)
    }
    
    @Test
    fun testDetectScriptEmpty() {
        val result = detector.detectScript("")
        assertNull("Empty text should return null", result)
    }
    
    @Test
    fun testDetectScriptWhitespace() {
        val result = detector.detectScript("   ")
        assertNull("Whitespace-only text should return null", result)
    }
    
    // ==================== Language Detection Tests ====================
    
    @Test
    fun testDetectLanguageHiragana() {
        val result = detector.detectLanguage("こんにちは")
        assertEquals("Hiragana text should be Japanese", "ja", result)
    }
    
    @Test
    fun testDetectLanguageKatakana() {
        val result = detector.detectLanguage("コンニチハ")
        assertEquals("Katakana text should be Japanese", "ja", result)
    }
    
    @Test
    fun testDetectLanguageHangul() {
        val result = detector.detectLanguage("안녕하세요")
        assertEquals("Hangul text should be Korean", "ko", result)
    }
    
    @Test
    fun testDetectLanguageHebrew() {
        val result = detector.detectLanguage("שלום")
        assertEquals("Hebrew text should be Hebrew", "he", result)
    }
    
    @Test
    fun testDetectLanguageLatin() {
        val result = detector.detectLanguage("hello world")
        assertEquals("Latin text should default to English", "en", result)
    }
    
    @Test
    fun testDetectLanguageChineseHanziOnly() {
        // Hanzi with no kana present - should use fallback
        val result = detector.detectLanguage("你好世界", fallbackLanguage = "zh")
        assertEquals("Hanzi-only text should use fallback language", "zh", result)
    }
    
    @Test
    fun testDetectLanguageJapaneseHanziWithKana() {
        // Hanzi mixed with hiragana - should detect as Japanese
        val result = detector.detectLanguage("日本語のテスト")
        assertEquals("Hanzi with kana should be Japanese", "ja", result)
    }
    
    @Test  
    fun testDetectLanguageJapaneseKanjiWithKatakana() {
        // Kanji mixed with katakana - should detect as Japanese
        val result = detector.detectLanguage("日本語テスト")
        assertEquals("Kanji with katakana should be Japanese", "ja", result)
    }
    
    @Test
    fun testDetectLanguageNoFallbackForUnknown() {
        val result = detector.detectLanguage("   ", fallbackLanguage = null)
        assertNull("Whitespace with no fallback should return null", result)
    }
    
    @Test
    fun testDetectLanguageFallbackApplied() {
        // Test that fallback is used when script cannot determine language
        val result = detector.detectLanguage("123", fallbackLanguage = "en")
        assertEquals("Numbers should use fallback language", "en", result)
    }
    
    // ==================== Segmentation Tests ====================
    
    @Test
    fun testSegmentByLanguageSingleLanguage() {
        val segments = detector.segmentByLanguage("こんにちは")
        assertEquals("Single language should produce one segment", 1, segments.size)
        assertEquals("Segment should be Japanese", "ja", segments[0].first)
        assertEquals("Segment text should match input", "こんにちは", segments[0].second)
    }
    
    @Test
    fun testSegmentByLanguageMixedJapaneseEnglish() {
        val segments = detector.segmentByLanguage("Helloこんにちは")
        assertTrue("Should produce at least 2 segments", segments.size >= 2)
        
        // Find English and Japanese segments
        val englishSegments = segments.filter { it.first == "en" }
        val japaneseSegments = segments.filter { it.first == "ja" }
        
        assertTrue("Should have English segment(s)", englishSegments.isNotEmpty())
        assertTrue("Should have Japanese segment(s)", japaneseSegments.isNotEmpty())
    }
    
    @Test
    fun testSegmentByLanguageMixedChineseJapanese() {
        // "你好世界" (Chinese hanzi) + "こんにちは" (Japanese kana)
        val segments = detector.segmentByLanguage("你好世界こんにちは")
        assertTrue("Should produce at least 2 segments", segments.size >= 2)
        
        // Chinese hanzi segment (no kana present, defaults to fallback)
        val hanziSegments = segments.filter { it.second == "你好世界" }
        // Japanese segment (kana present)
        val japaneseSegments = segments.filter { it.first == "ja" }
        
        assertTrue("Should have hanzi segment", hanziSegments.isNotEmpty())
        assertTrue("Should have Japanese kana segment", japaneseSegments.isNotEmpty())
    }
    
    @Test
    fun testSegmentByLanguageKoreanEnglish() {
        val segments = detector.segmentByLanguage("Hello안녕하세요World")
        assertTrue("Should produce at least 3 segments", segments.size >= 3)
        
        val englishSegments = segments.filter { it.first == "en" }
        val koreanSegments = segments.filter { it.first == "ko" }
        
        assertTrue("Should have English segments", englishSegments.isNotEmpty())
        assertTrue("Should have Korean segment", koreanSegments.isNotEmpty())
    }
    
    @Test
    fun testSegmentByLanguageHebrewEnglish() {
        val segments = detector.segmentByLanguage("HelloשלוםWorld")
        assertTrue("Should produce at least 3 segments", segments.size >= 3)
        
        val englishSegments = segments.filter { it.first == "en" }
        val hebrewSegments = segments.filter { it.first == "he" }
        
        assertTrue("Should have English segments", englishSegments.isNotEmpty())
        assertTrue("Should have Hebrew segment", hebrewSegments.isNotEmpty())
    }
    
    @Test
    fun testSegmentByLanguagePreservesOrder() {
        val segments = detector.segmentByLanguage("Hello世界こんにちは")
        
        // Should preserve order: (en, "Hello"), (??"世界"), (ja, "こんにちは")
        assertEquals("Should produce 3 segments", 3, segments.size)
        
        // Check that segments are in correct order
        assertTrue("First segment should be English", segments[0].second.contains("Hello"))
        assertTrue("Second segment should be Hanzi", segments[1].second.contains("世界"))
        assertTrue("Third segment should be Japanese kana", segments[2].second.contains("こんにちは"))
    }
    
    @Test
    fun testSegmentByLanguageEmpty() {
        val segments = detector.segmentByLanguage("")
        assertEquals("Empty string should produce empty list", 0, segments.size)
    }
    
    @Test
    fun testSegmentByLanguagePunctuation() {
        val segments = detector.segmentByLanguage("Hello, world!")
        
        // Punctuation and spaces should be grouped with adjacent text or separately
        assertTrue("Should produce at least 1 segment", segments.isNotEmpty())
    }
}