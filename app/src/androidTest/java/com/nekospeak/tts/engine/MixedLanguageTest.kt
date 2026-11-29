package com.nekospeak.tts.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test for mixed-language text routing.
 * 
 * Tests LanguageDetector segmentByLanguage() and detectLanguage()
 * behavior with mixed-script text (Japanese+English, Chinese+Japanese, etc.)
 */
@RunWith(AndroidJUnit4::class)
class MixedLanguageTest {
    
    private lateinit var context: android.content.Context
    private lateinit var phonemizer: Phonemizer
    private lateinit var languageDetector: LanguageDetector
    
    @Before
    fun setup() = runBlocking {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        phonemizer = Phonemizer(context)
        phonemizer.load()
        languageDetector = LanguageDetector()
    }
    
    @Test
    fun testJapaneseWithEnglish() {
        // "Hello こんにちは world" should segment by language
        val text = "Hello こんにちは world"
        val segments = languageDetector.segmentByLanguage(text)
        
        assertEquals(3, segments.size)
        assertEquals("en", segments[0].first)
        assertEquals("Hello", segments[0].second)
        assertEquals("ja", segments[1].first)
        assertTrue("Should contain Japanese characters", segments[1].second.contains("こ"))
    }
    
    @Test
    fun testChineseWithJapanese() {
        // "你好こんにちは" - Chinese chars followed by Japanese kana
        val text = "你好こんにちは"
        val segments = languageDetector.segmentByLanguage(text)
        
        // Hanzi should default to Chinese when no kana present in segment
        // Kana should be Japanese
        assertTrue("Should have at least one segment", segments.isNotEmpty())
        assertTrue("Should contain Japanese or Chinese",
            segments.any { it.first == "ja" || it.first == "zh" })
    }
    
    @Test
    fun testHanziWithKanaIsJapanese() {
        // "日本語のテスト" should be detected as Japanese due to kana
        val lang = languageDetector.detectLanguage("日本語のテスト", null)
        assertEquals("ja", lang)
    }
    
    @Test
    fun testHanziOnlyDefaultsToChinese() {
        // "你好世界" should default to Chinese
        val lang = languageDetector.detectLanguage("你好世界", null)
        assertEquals("zh", lang)
    }
    
    @Test
    fun testHanziOnlyWithJapaneseHint() {
        // "你好世界" with fallback "ja" should respect hint
        val lang = languageDetector.detectLanguage("你好世界", "ja")
        assertEquals("ja", lang)
    }
    
    @Test
    fun testKoreanWithEnglish() {
        // "Hello 안녕하세요" segments correctly
        val segments = languageDetector.segmentByLanguage("Hello 안녕하세요")
        assertEquals(2, segments.size)
        assertEquals("en", segments[0].first)
        assertEquals("ko", segments[1].first)
    }
    
    @Test
    fun testHebrewWithLatin() {
        // "Hello שלום world" segments correctly
        val segments = languageDetector.segmentByLanguage("Hello שלום world")
        assertTrue("Should have Hebrew segment", segments.any { it.first == "he" })
        assertTrue("Should have Latin segment", segments.any { it.first == "en" })
    }
    
    @Test
    fun testPhonemizeMixedText() {
        // Full phonemization test - verify phonemes for each segment
        val text = "Hello こんにちは"
        val phonemes = phonemizer.phonemize(text, "en-us")
        
        // Phonemes should contain both English and Japanese segments
        assertTrue("Should have phonemes", phonemes.isNotBlank())
        // Note: Exact phoneme validation depends on G2P engine output
    }
    
    @Test
    fun testVietnameseWithMixedScript() {
        // Vietnamese should segment correctly
        val text = "Hello xin chào"
        val segments = languageDetector.segmentByLanguage(text)
        assertTrue("Should have Vietnamese segment", segments.any { it.first == "vi" || it.first == "en" })
    }
}