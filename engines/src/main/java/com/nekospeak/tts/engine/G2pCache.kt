package com.nekospeak.tts.engine

import java.util.LinkedHashMap

/**
 * Per-language LRU cache for G2P phoneme results.
 * 
 * Provides memory-efficient caching with:
 * - Separate caches per language
 * - LRU eviction within each language cache
 * - Memory pressure callback support (onTrimMemory)
 * - Ability to evict all caches except current language
 */
class G2pCache(
    private val maxSizePerLanguage: Int = 500,
    private val maxTotalSizeBytes: Long = 10 * 1024 * 1024  // 10MB default
) {
    
    private val languageCaches = mutableMapOf<String, LinkedHashMap<String, String>>()
    
    /**
     * Current language for cache eviction decisions.
     * When memory pressure occurs, we keep the current language's cache.
     */
    private var currentLanguage: String = "en-us"
    
    /**
     * Set the current language for cache eviction decisions.
     */
    @Synchronized
    fun setCurrentLanguage(language: String) {
        currentLanguage = language
    }
    
    /**
     * Get a cached phoneme result for a word in a specific language.
     * 
     * @param language Language code (e.g., "en-us", "ja", "zh")
     * @param word Word to look up
     * @return Cached phoneme string, or null if not found
     */
    @Synchronized
    fun get(language: String, word: String): String? {
        return languageCaches[language]?.get(word)
    }
    
    /**
     * Store a phoneme result in the cache.
     * 
     * @param language Language code
     * @param word Word that was phonemized
     * @param phonemes Phoneme result to cache
     */
    @Synchronized
    fun put(language: String, word: String, phonemes: String) {
        val cache = languageCaches.getOrPut(language) {
            object : LinkedHashMap<String, String>(maxSizePerLanguage, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
                    return size > maxSizePerLanguage
                }
            }
        }
        cache[word] = phonemes
    }
    
    /**
     * Evict all language caches except the specified one.
     * 
     * Used when memory pressure requires releasing caches for non-current languages.
     * 
     * @param keepLanguage Language to keep (typically the current one being processed)
     */
    @Synchronized
    fun evictLanguagesExcept(keepLanguage: String) {
        val keysToRemove = languageCaches.keys.filter { it != keepLanguage }
        for (key in keysToRemove) {
            languageCaches.remove(key)
        }
    }
    
    /**
     * Clear all language caches.
     */
    @Synchronized
    fun clear() {
        languageCaches.clear()
    }
    
    /**
     * Estimate total memory usage in bytes.
     * 
     * Rough estimate: each entry ~100 bytes (word string + phoneme string + overhead)
     */
    @Synchronized
    fun estimateSize(): Long {
        var totalEntries = 0
        for (cache in languageCaches.values) {
            totalEntries += cache.size
        }
        // Rough estimate: ~100 bytes per entry
        return totalEntries.toLong() * 100
    }
    
    /**
     * Handle Android memory pressure callback.
     * 
     * Maps ComponentCallbacks2 trim level to appropriate cache eviction.
     * 
     * @param level TRIM_MEMORY_* level from Android
     */
    fun onTrimMemory(level: Int) {
        when (level) {
            TRIM_MEMORY_UI_HIDDEN,
            TRIM_MEMORY_RUNNING_MODERATE -> {
                // Light pressure: evict non-current language caches
                evictLanguagesExcept(currentLanguage)
            }
            TRIM_MEMORY_RUNNING_LOW,
            TRIM_MEMORY_RUNNING_CRITICAL,
            TRIM_MEMORY_COMPLETE -> {
                // Critical pressure: clear all caches
                clear()
            }
            TRIM_MEMORY_BACKGROUND,
            TRIM_MEMORY_MODERATE -> {
                // Background or moderate: evict half
                evictFraction(0.5f)
            }
        }
    }
    
    /**
     * Deprecated callback for older Android versions.
     * Clears all caches as last resort.
     */
    fun onLowMemory() {
        clear()
    }
    
    private fun evictFraction(fraction: Float) {
        for (cache in languageCaches.values) {
            val entriesToRemove = (cache.size * fraction).toInt()
            if (entriesToRemove > 0) {
                val iterator = cache.keys.iterator()
                var removed = 0
                while (iterator.hasNext() && removed < entriesToRemove) {
                    iterator.next()
                    iterator.remove()
                    removed++
                }
            }
        }
    }
    
    companion object {
        // ComponentCallbacks2 constants for reference
        const val TRIM_MEMORY_UI_HIDDEN = 20
        const val TRIM_MEMORY_RUNNING_MODERATE = 10
        const val TRIM_MEMORY_RUNNING_LOW = 15
        const val TRIM_MEMORY_RUNNING_CRITICAL = 40
        const val TRIM_MEMORY_BACKGROUND = 40
        const val TRIM_MEMORY_MODERATE = 60
        const val TRIM_MEMORY_COMPLETE = 80
    }
}