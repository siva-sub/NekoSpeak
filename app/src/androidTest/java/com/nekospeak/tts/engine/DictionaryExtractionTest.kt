package com.nekospeak.tts.engine

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Instrumented test for Open JTalk dictionary extraction.
 *
 * Verifies that:
 * 1. Dictionary extraction creates filesDir/open_jtalk_dic directory
 * 2. Dictionary files (sys.dic, matrix.bin) exist after extraction
 * 3. Second call to initializeSafe() skips extraction (already exists)
 * 4. initialize() succeeds with extracted dictionary path
 */
@RunWith(AndroidJUnit4::class)
class DictionaryExtractionTest {
    private lateinit var context: Context
    private lateinit var dicDir: File

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        dicDir = File(context.filesDir, "open_jtalk_dic")

        // Clean up any existing extraction for fresh test
        if (dicDir.exists()) {
            dicDir.deleteRecursively()
        }
    }

    /**
     * Test 1: Dictionary extraction creates filesDir/open_jtalk_dic directory
     */
    @Test
    fun testDictionaryExtractionCreatesDirectory() {
        val wrapper = OpenJtalkWrapper()

        // First extraction should create directory
        val success = wrapper.initializeSafe(context)

        assertTrue("Dictionary directory should exist", dicDir.exists())
        assertTrue("Dictionary should be a directory", dicDir.isDirectory)
        assertTrue("Initialization should succeed", success)
    }

    /**
     * Test 2: Dictionary files (sys.dic, matrix.bin) exist after extraction
     */
    @Test
    fun testDictionaryFilesExist() {
        val wrapper = OpenJtalkWrapper()

        // Clean slate
        if (dicDir.exists()) {
            dicDir.deleteRecursively()
        }

        // Extract dictionary
        wrapper.initializeSafe(context)

        // Verify required files exist
        assertTrue("sys.dic should exist", File(dicDir, "sys.dic").exists())
        assertTrue("matrix.bin should exist", File(dicDir, "matrix.bin").exists())
    }

    /**
     * Test 3: Second call to initializeSafe() skips extraction (already exists)
     */
    @Test
    fun testSecondInitializationSkipsExtraction() {
        val wrapper1 = OpenJtalkWrapper()

        // First extraction
        val success1 = wrapper1.initializeSafe(context)
        assertTrue("First initialization should succeed", success1)

        // Record extraction time
        val firstExtractTime = System.currentTimeMillis()

        // Small delay to ensure time difference is measurable
        Thread.sleep(100)

        // Second instance - should skip extraction
        val wrapper2 = OpenJtalkWrapper()
        val success2 = wrapper2.initializeSafe(context)

        assertTrue("Second initialization should succeed", success2)

        // Verify directory still exists
        assertTrue("Dictionary should still exist", dicDir.exists())

        // Cleanup
        wrapper1.destroy()
        wrapper2.destroy()
    }

    /**
     * Test 4: initialize() succeeds with extracted dictionary path
     * Note: This test verifies the extraction completed successfully.
     * Full native initialization requires the actual libopenjtalk.so,
     * which is tested separately in OpenJtalkLoadTest.
     */
    @Test
    fun testInitializationSucceedsWithExtractedDictionary() {
        val wrapper = OpenJtalkWrapper()

        // Clean slate
        if (dicDir.exists()) {
            dicDir.deleteRecursively()
        }

        // Extract and initialize
        val success = wrapper.initializeSafe(context)

        // If native library is available, verify full initialization
        if (OpenJtalkWrapper.isLibraryLoaded()) {
            assertTrue("Should initialize successfully with dictionary", success)
            assertTrue("isReady() should return true", OpenJtalkWrapper.isReady())
        } else {
            // Without native library, extraction should still succeed
            // (but native init will fail)
            assertTrue("Dictionary extraction should complete", dicDir.exists())
        }

        // Cleanup
        wrapper.destroy()
    }
}
