package com.nekospeak.tts.engine

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Memory-mapped binary dictionary loader for efficient phoneme lookups.
 * 
 * Binary format:
 * - Header (32 bytes):
 *   - magic (Int): 0x4E533031 ("NS01")
 *   - version (Int): 1
 *   - entryCount (Int): number of entries
 *   - hashTableOffset (Int): offset to hash table from file start
 *   - stringTableOffset (Int): offset to string table from file start
 *   - stringTableSize (Int): size of string table in bytes
 *   - reserved (8 bytes): future use
 * - Hash table (entryCount * 8 bytes):
 *   - Sorted array of (wordHash: Int, phonemeOffset: Int) pairs
 * - String table:
 *   - Length-prefixed UTF-8 phoneme strings
 */
class BinaryDictionary internal constructor(
    private val buffer: ByteBuffer,
    private val entryCount: Int,
    private val hashTableOffset: Int,
    private val stringTableOffset: Int
) {
    /**
     * Look up a word in the dictionary using binary search.
     * @param word The word to look up
     * @return The phoneme string, or null if not found
     */
    fun lookup(word: String): String? {
        if (entryCount == 0) return null
        
        val targetHash = word.hashCode()
        
        // Binary search in hash table
        var low = 0
        var high = entryCount - 1
        
        while (low <= high) {
            val mid = (low + high) ushr 1
            val entryOffset = hashTableOffset + (mid * 8)
            
            buffer.position(entryOffset)
            val hash = buffer.int
            val phonemeOffset = buffer.int
            
            when {
                hash < targetHash -> low = mid + 1
                hash > targetHash -> high = mid - 1
                else -> {
                    // Found matching hash
                    return readPhoneme(phonemeOffset)
                }
            }
        }
        
        return null
    }
    
    private fun readPhoneme(offset: Int): String {
        val absoluteOffset = stringTableOffset + offset
        buffer.position(absoluteOffset)
        
        // Length-prefixed string (2-byte little-endian length)
        val lengthLow = buffer.get().toInt() and 0xFF
        val lengthHigh = buffer.get().toInt() and 0xFF
        val length = lengthLow or (lengthHigh shl 8)
        
        if (length <= 0 || length > 10000) {
            return ""
        }
        
        val bytes = ByteArray(length)
        buffer.get(bytes)
        return String(bytes, Charsets.UTF_8)
    }
}

/**
 * Factory for opening binary dictionaries from files.
 */
object BinaryDictionaryLoader {
    // Binary format constants
    const val MAGIC = 0x4E533031  // "NS01" in little-endian
    const val VERSION = 1
    const val HEADER_SIZE = 32
    
    /**
     * Open a binary dictionary file using memory mapping.
     * @param file The dictionary file to open
     * @return A BinaryDictionary instance, or null if the file format is invalid
     */
    fun open(file: File): BinaryDictionary? {
        return try {
            if (!file.exists() || file.length() < HEADER_SIZE) {
                return null
            }
            
            val channel = FileChannel.open(file.toPath())
            val buffer = channel.map(FileChannel.MapMode.READ_ONLY, 0, file.length())
            buffer.order(ByteOrder.LITTLE_ENDIAN)
            
            // Validate header
            buffer.position(0)
            val magic = buffer.int
            val version = buffer.int
            val entryCount = buffer.int
            val hashTableOffset = buffer.int
            val stringTableOffset = buffer.int
            val stringTableSize = buffer.int
            // Skip reserved (8 bytes)
            
            if (magic != MAGIC) {
                return null
            }
            
            if (version != VERSION) {
                return null
            }
            
            BinaryDictionary(buffer, entryCount, hashTableOffset, stringTableOffset)
        } catch (e: Exception) {
            null
        }
    }
}