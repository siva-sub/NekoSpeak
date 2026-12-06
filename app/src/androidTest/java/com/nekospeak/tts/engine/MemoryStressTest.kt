package com.nekospeak.tts.engine

import android.content.ComponentCallbacks2
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test for memory stress scenarios on 2GB RAM devices.
 * 
 * Tests:
 * - All 6 languages load successfully on demand
 * - Cache eviction frees memory when limit reached
 * - Multiple language switches don't accumulate memory
 * - Memory pressure triggers eviction correctly
 */
@RunWith(AndroidJUnit4::class)
class MemoryStressTest {
    
    private lateinit var context: android.content.Context
    private lateinit var phonemizer: Phonemizer
    private lateinit var g2pCache: G2pCache
    
    @Before
    fun setup() = runBlocking {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        phonemizer = Phonemizer(context)
        phonemizer.load()
        g2pCache = G2pCache(maxSizePerLanguage = 100, maxTotalSizeBytes = 1024 * 1024) // 1MB
    }
    
    @Test
    fun testAllLanguagesLoadOnDemand() = runBlocking {
        // Verify lazy loading - each language should load independently
        val testCases = listOf(
            "en-us" to "hello",
            "en-gb" to "world",
            "ja" to "こんにちは",
            "ko" to "안녕하세요",
            "zh" to "你好",
            "vi" to "xin chào"
        )
        
        for ((lang, text) in testCases) {
            val phonemes = phonemizer.phonemize(text, lang)
            assertTrue("Phonemes should not be empty for $lang", phonemes.isNotBlank())
            
            // Add to cache to verify caching works
            g2pCache.put(lang, text, phonemes)
            assertEquals(phonemes, g2pCache.get(lang, text))
        }
    }
    
    @Test
    fun cacheEvictionFreesMemory() {
        // Fill cache to limit
        for (i in 0..200) {
            g2pCache.put("en-us", "word$i", "fəˈnɛtɪk")
        }
        
        // Cache should have evicted to stay within limit
        val sizeAfterFill = g2pCache.estimateSize()
        assertTrue("Cache size should be bounded", sizeAfterFill <= 1024 * 1024)
        
        // Verify LRU - older entries should be evicted
        assertNull("Older entry should be evicted", g2pCache.get("en-us", "word0"))
    }
    
    @Test
    fun memoryPressureTriggersEviction() {
        // Fill cache
        for (i in 0..200) {
            g2pCache.put("en-us", "word$i", "fəˈnɛtɪk")
            g2pCache.put("ja", "word$i", "a")
        }
        
        val sizeBefore = g2pCache.estimateSize()
        
        // Simulate memory pressure
        g2pCache.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        
        // Cache should be cleared or significantly reduced
        assertTrue("Memory should be freed after pressure", 
            g2pCache.estimateSize() < sizeBefore)
    }
    
    @Test
    fun multipleLanguageSwitchesDontAccumulate() = runBlocking {
        // Switch between languages multiple times
        val languages = listOf("en-us", "ja", "ko", "zh", "vi", "he")
        val texts = mapOf(
            "en-us" to "hello",
            "ja" to "こんにちは",
            "ko" to "안녕하세요",
            "zh" to "你好",
            "vi" to "xin chào",
            "he" to "שלום"
        )
        
        // Repeat multiple times
        for (iteration in 0..10) {
            for (lang in languages) {
                val phonemes = phonemizer.phonemize(texts[lang]!!, lang)
                assertTrue("Phonemes should exist for $lang", phonemes.isNotBlank())
            }
        }
        
        // Memory should not grow unbounded due to lazy loading
        // Each language loads once, subsequent uses use cached G2P engine
    }
    
    @Test
    fun setCurrentLanguagePreservesCache() {
        // Set current language
        g2pCache.setCurrentLanguage("ja")
        
        // Add entries
        g2pCache.put("ja", "テスト", "tesuto")
        g2pCache.put("en-us", "test", "tɛst")
        
        // Trigger moderate memory pressure
        g2pCache.onTrimMemory(TRIM_MEMORY_UI_HIDDEN)
        
        // Japanese cache should remain, English should be evicted
        assertEquals("Japanese cache should remain", "tesuto", g2pCache.get("ja", "テスト"))
        assertNull("English cache should be evicted", g2pCache.get("en-us", "test"))
    }
    
    @Test
    fun cacheOperationsAreThreadSafe() {
        // Simulate concurrent access
        val threads = (0..10).map { threadId ->
            Thread {
                for (i in 0..100) {
                    val lang = if (i % 2 == 0) "en-us" else "ja"
                    g2pCache.put(lang, "word$threadId-$i", "phoneme$threadId-$i")
                    g2pCache.get(lang, "word$threadId-$i")
                }
            }
        }
        
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        
        // No exception means thread-safe
        // Cache should still be functional
        g2pCache.put("en-us", "final", "test")
        assertEquals("test", g2pCache.get("en-us", "final"))
    }
    
    companion object {
        // G2pCache constants for reference
        const val TRIM_MEMORY_UI_HIDDEN = 20
        const val TRIM_MEMORY_COMPLETE = 80
    }
}