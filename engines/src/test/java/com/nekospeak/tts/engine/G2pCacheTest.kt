package com.nekospeak.tts.engine

import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test

/**
 * Unit tests for G2pCache.
 * Tests per-language LRU cache with memory-aware eviction.
 */
class G2pCacheTest {

    private lateinit var cache: G2pCache

    @Before
    fun setup() {
        // Create cache with small limits for testing
        cache = G2pCache(maxSizePerLanguage = 3, maxTotalSizeBytes = 1024)
    }

    @After
    fun cleanup() {
        cache.clear()
    }

    // ========== Test Cases ==========

    @Test
    fun testPutAndGetStoresAndRetrievesPhonemes() {
        cache.put("en-us", "hello", "həˈloʊ")
        cache.put("en-us", "world", "wɜːld")
        
        assertEquals("həˈloʊ", cache.get("en-us", "hello"))
        assertEquals("wɜːld", cache.get("en-us", "world"))
    }

    @Test
    fun testGetReturnsNullForMissingWord() {
        assertNull(cache.get("en-us", "missing"))
    }

    @Test
    fun testLruEvictionRemovesOldestEntriesWhenCacheFull() {
        // Fill cache to limit (3)
        cache.put("en-us", "one", "wʌn")
        cache.put("en-us", "two", "tuː")
        cache.put("en-us", "three", "θriː")
        
        // All should be present
        assertEquals("wʌn", cache.get("en-us", "one"))
        assertEquals("tuː", cache.get("en-us", "two"))
        assertEquals("θriː", cache.get("en-us", "three"))
        
        // Add one more - should evict "one" (oldest accessed)
        cache.put("en-us", "four", "fɔːr")
        
        // "one" should be evicted
        assertNull("Oldest entry should be evicted", cache.get("en-us", "one"))
        assertEquals("tuː", cache.get("en-us", "two"))
        assertEquals("θriː", cache.get("en-us", "three"))
        assertEquals("fɔːr", cache.get("en-us", "four"))
    }

    @Test
    fun testEvictLanguagesExceptKeepsOnlySpecifiedLanguage() {
        // Add entries for multiple languages
        cache.put("en-us", "hello", "həˈloʊ")
        cache.put("en-gb", "hello", "həˈləʊ")
        cache.put("ja", "こんにちは", "koɴnitiwa")
        
        // All should be present
        assertEquals("həˈloʊ", cache.get("en-us", "hello"))
        assertEquals("həˈləʊ", cache.get("en-gb", "hello"))
        assertEquals("koɴnitiwa", cache.get("ja", "こんにちは"))
        
        // Evict all except en-us
        cache.evictLanguagesExcept("en-us")
        
        // Only en-us should remain
        assertEquals("həˈloʊ", cache.get("en-us", "hello"))
        assertNull("en-gb should be evicted", cache.get("en-gb", "hello"))
        assertNull("ja should be evicted", cache.get("ja", "こんにちは"))
    }

    @Test
    fun testClearRemovesAllLanguageCaches() {
        cache.put("en-us", "hello", "həˈloʊ")
        cache.put("ja", "こんにちは", "koɴnitiwa")
        
        assertEquals("həˈloʊ", cache.get("en-us", "hello"))
        assertEquals("koɴnitiwa", cache.get("ja", "こんにちは"))
        
        cache.clear()
        
        assertNull(cache.get("en-us", "hello"))
        assertNull(cache.get("ja", "こんにちは"))
    }

    @Test
    fun testMultiLanguageHandlesSeparateCachesPerLanguage() {
        // Same word in different languages with different pronunciations
        cache.put("en-us", "hello", "həˈloʊ")
        cache.put("en-gb", "hello", "həˈləʊ")
        cache.put("ja", "hello", "haˈroʊ")  // Japanese pronunciation
        
        // Each language has its own cache
        assertEquals("həˈloʊ", cache.get("en-us", "hello"))
        assertEquals("həˈləʊ", cache.get("en-gb", "hello"))
        assertEquals("haˈroʊ", cache.get("ja", "hello"))
    }

    @Test
    fun testAccessOrderUpdatesOnGet() {
        // Fill cache
        cache.put("en-us", "one", "wʌn")
        cache.put("en-us", "two", "tuː")
        cache.put("en-us", "three", "θriː")
        
        // Access "one" to make it most recently used
        cache.get("en-us", "one")
        
        // Add one more - should evict "two" (now oldest), not "one"
        cache.put("en-us", "four", "fɔːr")
        
        // "one" should still be present (was accessed recently)
        assertEquals("wʌn", cache.get("en-us", "one"))
        // "two" should be evicted (oldest after "one" was accessed)
        assertNull("Oldest unaccessed entry should be evicted", cache.get("en-us", "two"))
    }

    @Test
    fun testEstimateSizeReturnsReasonableEstimate() {
        // Empty cache has size 0
        val initialSize = cache.estimateSize()
        assertTrue("Empty cache should have small size", initialSize < 100)
        
        // Add entries
        cache.put("en-us", "hello", "həˈloʊ")
        cache.put("en-us", "world", "wɜːld")
        
        val newSize = cache.estimateSize()
        assertTrue("Cache should grow with entries", newSize > initialSize)
    }
}