package com.nekospeak.tts.engine

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Unit tests for BinaryDictionaryLoader.
 * Tests memory-mapped file access for dictionary reading.
 */
class BinaryDictionaryTest {
    private lateinit var tempDir: File
    private lateinit var validDictionary: File
    private lateinit var invalidMagicDictionary: File
    private lateinit var unsupportedVersionDictionary: File

    @Before
    fun setup() {
        tempDir =
            java.nio.file.Files
                .createTempDirectory("binary_dict_test")
                .toFile()

        // Create a valid test dictionary with format:
        // Header (32 bytes): magic (4), version (4), entryCount (4), hashTableOffset (4),
        //                   stringTableOffset (4), stringTableSize (4), reserved (8)
        // Hash table: sorted array of (wordHash: Int, phonemeOffset: Int) pairs
        // String table: length-prefixed UTF-8 phoneme strings
        validDictionary = File(tempDir, "valid_dict.bin")
        createValidDictionary(validDictionary)

        // Create dictionary with invalid magic number
        invalidMagicDictionary = File(tempDir, "invalid_magic.bin")
        createInvalidMagicDictionary(invalidMagicDictionary)

        // Create dictionary with unsupported version
        unsupportedVersionDictionary = File(tempDir, "unsupported_version.bin")
        createUnsupportedVersionDictionary(unsupportedVersionDictionary)
    }

    @After
    fun cleanup() {
        tempDir.deleteRecursively()
    }

    // ========== Test Helper Functions ==========

    private fun createValidDictionary(file: File) {
        val entries =
            listOf(
                Pair("hello", "həˈloʊ"),
                Pair("world", "wɜːld"),
                Pair("test", "tɛst"),
            )

        writeBinaryDictionary(file, entries)
    }

    private fun createInvalidMagicDictionary(file: File) {
        RandomAccessFile(file, "rw").use { raf ->
            val channel = raf.channel
            val buffer = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)

            // Wrong magic number
            buffer.putInt(0x12345678) // Invalid magic
            buffer.putInt(1) // version
            buffer.putInt(0) // entryCount
            buffer.putInt(32) // hashTableOffset
            buffer.putInt(32) // stringTableOffset
            buffer.putInt(0) // stringTableSize
            buffer.put(ByteArray(8)) // reserved

            buffer.flip()
            channel.write(buffer)
        }
    }

    private fun createUnsupportedVersionDictionary(file: File) {
        RandomAccessFile(file, "rw").use { raf ->
            val channel = raf.channel
            val buffer = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)

            buffer.putInt(BinaryDictionaryLoader.MAGIC) // Valid magic
            buffer.putInt(999) // Unsupported version
            buffer.putInt(0) // entryCount
            buffer.putInt(32) // hashTableOffset
            buffer.putInt(32) // stringTableOffset
            buffer.putInt(0) // stringTableSize
            buffer.put(ByteArray(8)) // reserved

            buffer.flip()
            channel.write(buffer)
        }
    }

    private fun writeBinaryDictionary(
        file: File,
        entries: List<Pair<String, String>>,
    ) {
        val wordHashes =
            entries
                .map { (word, _) ->
                    word.hashCode()
                }.sorted()

        // Build string table first to know offsets
        val stringTable = ByteArrayOutputStream()
        val phonemeOffsets = mutableMapOf<String, Int>()
        var currentOffset = 0

        for ((word, phoneme) in entries) {
            val phonemeBytes = phoneme.toByteArray(Charsets.UTF_8)
            phonemeOffsets[word] = currentOffset
            // Length-prefixed string: 2-byte length + UTF-8 bytes
            stringTable.write((phonemeBytes.size and 0xFF).toByte().toInt())
            stringTable.write((phonemeBytes.size shr 8).toByte().toInt())
            stringTable.write(phonemeBytes)
            currentOffset += 2 + phonemeBytes.size
        }

        val stringTableBytes = stringTable.toByteArray()
        val hashTableOffset = BinaryDictionaryLoader.HEADER_SIZE
        val hashTableSize = entries.size * 8 // Each entry: Int hash + Int offset = 8 bytes
        val stringTableOffset = hashTableOffset + hashTableSize

        RandomAccessFile(file, "rw").use { raf ->
            val channel = raf.channel

            // Write header
            val headerBuffer =
                ByteBuffer
                    .allocate(BinaryDictionaryLoader.HEADER_SIZE)
                    .order(ByteOrder.LITTLE_ENDIAN)

            headerBuffer.putInt(BinaryDictionaryLoader.MAGIC) // magic
            headerBuffer.putInt(BinaryDictionaryLoader.VERSION) // version
            headerBuffer.putInt(entries.size) // entryCount
            headerBuffer.putInt(hashTableOffset) // hashTableOffset
            headerBuffer.putInt(stringTableOffset) // stringTableOffset
            headerBuffer.putInt(stringTableBytes.size) // stringTableSize
            headerBuffer.put(ByteArray(8)) // reserved
            headerBuffer.flip()
            channel.write(headerBuffer)

            // Write hash table (sorted by hash)
            val hashTableBuffer =
                ByteBuffer
                    .allocate(hashTableSize)
                    .order(ByteOrder.LITTLE_ENDIAN)

            val sortedEntries = entries.sortedBy { it.first.hashCode() }
            for ((word, _) in sortedEntries) {
                hashTableBuffer.putInt(word.hashCode())
                hashTableBuffer.putInt(phonemeOffsets[word]!!)
            }
            hashTableBuffer.flip()
            channel.write(hashTableBuffer)

            // Write string table
            channel.write(ByteBuffer.wrap(stringTableBytes))
        }
    }

    // ========== Test Cases ==========

    @Test
    fun testLookupReturnsCorrectPhonemeForKnownWord() {
        val dict = BinaryDictionaryLoader.open(validDictionary)

        assertNotNull("Dictionary should open successfully", dict)

        val phoneme = dict?.lookup("hello")
        assertNotNull("Should find 'hello'", phoneme)
        assertEquals("həˈloʊ", phoneme)

        val phoneme2 = dict?.lookup("world")
        assertNotNull("Should find 'world'", phoneme2)
        assertEquals("wɜːld", phoneme2)

        val phoneme3 = dict?.lookup("test")
        assertNotNull("Should find 'test'", phoneme3)
        assertEquals("tɛst", phoneme3)
    }

    @Test
    fun testLookupReturnsNullForUnknownWord() {
        val dict = BinaryDictionaryLoader.open(validDictionary)

        assertNotNull("Dictionary should open successfully", dict)

        val phoneme = dict?.lookup("unknown")
        assertNull("Should return null for unknown word", phoneme)
    }

    @Test
    fun testInvalidMagicHandlesGracefully() {
        val dict = BinaryDictionaryLoader.open(invalidMagicDictionary)

        assertNull("Should return null for invalid magic number", dict)
    }

    @Test
    fun testUnsupportedVersionHandlesGracefully() {
        val dict = BinaryDictionaryLoader.open(unsupportedVersionDictionary)

        assertNull("Should return null for unsupported version", dict)
    }

    @Test
    fun testEmptyDictionaryOpensSuccessfully() {
        val emptyDict = File(tempDir, "empty_dict.bin")
        writeBinaryDictionary(emptyDict, emptyList())

        val dict = BinaryDictionaryLoader.open(emptyDict)

        assertNotNull("Empty dictionary should open", dict)
        assertNull("Lookup in empty dict should return null", dict?.lookup("any"))
    }

    @Test
    fun testBinarySearchWorksForMultipleEntries() {
        // Create dictionary with many entries to test binary search
        val manyEntries =
            (1..100).map { i ->
                Pair("word$i", "fəˈnɛtɪk$i")
            }

        val largeDict = File(tempDir, "large_dict.bin")
        writeBinaryDictionary(largeDict, manyEntries)

        val dict = BinaryDictionaryLoader.open(largeDict)
        assertNotNull("Large dictionary should open", dict)

        // Test various lookups
        assertEquals("fəˈnɛtɪk1", dict?.lookup("word1"))
        assertEquals("fəˈnɛtɪk50", dict?.lookup("word50"))
        assertEquals("fəˈnɛtɪk100", dict?.lookup("word100"))
        assertNull("Non-existent word returns null", dict?.lookup("word101"))
    }

    @Test
    fun testUnicodePhonemesStoredCorrectly() {
        val unicodeEntries =
            listOf(
                Pair("japanese", "dʒæpəˈniːz"),
                Pair("niño", "ˈniɲo"),
                Pair("café", "kæˈfeɪ"),
            )

        val unicodeDict = File(tempDir, "unicode_dict.bin")
        writeBinaryDictionary(unicodeDict, unicodeEntries)

        val dict = BinaryDictionaryLoader.open(unicodeDict)
        assertNotNull("Unicode dictionary should open", dict)

        assertEquals("dʒæpəˈniːz", dict?.lookup("japanese"))
        assertEquals("ˈniɲo", dict?.lookup("niño"))
        assertEquals("kæˈfeɪ", dict?.lookup("café"))
    }
}
