package com.nekospeak.tts.engine

import android.content.ComponentCallbacks2
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test for memory pressure handling in G2pCache.
 * 
 * Tests onTrimMemory() callback behavior:
 * - Evict non-current languages on moderate pressure
 * - Clear all caches on critical pressure
 * - onLowMemory() as fallback for deprecated callback
 */
@RunWith(AndroidJUnit4::class)
class MemoryTest {
    
    private lateinit var g2pCache: G2pCache
    
    @Before
    fun setup() {
        g2pCache = G2pCache(maxSizePerLanguage = 100)
    }
    
    @Test
    fun testEvictNonCurrentLanguages() {
        // Add entries for multiple languages
        g2pCache.put("en-us", "hello", "həˈloʊ")
        g2pCache.put("en-us", "world", "wɜːrld")
        g2pCache.put("ja", "こんにちは", "koɴnʲiça")
        g2pCache.put("zh", "你好", "ni3xau3")
        
        // Set current language
        g2pCache.setCurrentLanguage("en-us")
        
        // Simulate TRIM_MEMORY_UI_HIDDEN (moderate pressure)
        g2pCache.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        
        // Verify only English cache remains
        assertEquals("həˈloʊ", g2pCache.get("en-us", "hello"))
        assertEquals("wɜːrld", g2pCache.get("en-us", "world"))
        assertNull("Japanese cache should be evicted", g2pCache.get("ja", "こんにちは"))
        assertNull("Chinese cache should be evicted", g2pCache.get("zh", "你好"))
    }
    
    @Test
    fun testClearAllOnCritical() {
        // Add entries
        g2pCache.put("en-us", "hello", "həˈloʊ")
        g2pCache.put("ja", "こんにちは", "koɴnʲiça")
        
        // Simulate TRIM_MEMORY_COMPLETE (critical pressure)
        g2pCache.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        
        // Verify all cleared
        assertNull(g2pCache.get("en-us", "hello"))
        assertNull(g2pCache.get("ja", "こんにちは"))
    }
    
    @Test
    fun testOnLowMemory() {
        g2pCache.put("en-us", "hello", "həˈloʊ")
        g2pCache.setCurrentLanguage("ja")
        
        g2pCache.onLowMemory()
        
        assertNull(g2pCache.get("en-us", "hello"))
    }
}