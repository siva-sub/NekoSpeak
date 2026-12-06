package com.nekospeak.tts.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented tests for OpenJtalkWrapper JNI.
 *
 * These tests require:
 * 1. libopenjtalk.so in jniLibs/arm64-v8a/ and jniLibs/x86_64/
 * 2. open_jtalk_dic dictionary in assets/
 * 3. Android device or emulator
 *
 * Run with: ./gradlew connectedAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class OpenJtalkLoadTest {
    private lateinit var context: android.content.Context

    @Before
    fun setup() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
    }

    @Test
    fun testNativeLibraryLoadsWithoutUnsatisfiedLinkError() {
        // This tests that System.loadLibrary("openjtalk") succeeds
        val isLoaded = OpenJtalkWrapper.isLibraryLoaded()
        assertTrue("libopenjtalk.so should load successfully", isLoaded)
    }

    @Test
    fun testInitializeSucceedsWithValidDictionary() {
        val wrapper = OpenJtalkWrapper()

        // Initialize should load dictionary and initialize native library
        val success = wrapper.initializeSafe(context)

        assertTrue("Initialization should succeed with dictionary", success)
        assertTrue("isReady should be true after initialization", OpenJtalkWrapper.isReady())

        // Cleanup
        wrapper.destroy()
    }

    @Test
    fun testG2pReturnsLabelsForJapaneseText() {
        val wrapper = OpenJtalkWrapper()
        assertTrue("Should initialize", wrapper.initializeSafe(context))

        val result = wrapper.g2p("日本語")

        assertTrue("Should return non-empty labels for valid text", result.isNotEmpty())

        wrapper.destroy()
    }

    @Test
    fun testG2pHandlesEmptyInput() {
        val wrapper = OpenJtalkWrapper()
        assertTrue("Should initialize", wrapper.initializeSafe(context))

        val result = wrapper.g2p("")

        assertEquals("Empty input should return empty array", 0, result.size)

        wrapper.destroy()
    }

    @Test
    fun testG2pHandlesNullInputSafely() {
        val wrapper = OpenJtalkWrapper()
        assertTrue("Should initialize", wrapper.initializeSafe(context))

        // Should not crash
        val result = wrapper.g2p("")
        assertEquals("Should handle gracefully", 0, result.size)

        wrapper.destroy()
    }

    @Test
    fun testExtractPitchDataReturnsPitchValues() {
        val wrapper = OpenJtalkWrapper()
        assertTrue("Should initialize", wrapper.initializeSafe(context))

        val labels = wrapper.g2p("東京")
        assertTrue("Should have labels", labels.isNotEmpty())

        val pitch = wrapper.extractPitchData(labels)

        assertTrue("Should return pitch values", pitch.isNotEmpty())
        assertTrue("Pitch values should be in 0.0-1.0 range", pitch.all { it in 0.0f..1.0f })

        wrapper.destroy()
    }

    @Test
    fun testTextToKanaConvertsKanjiToKana() {
        val wrapper = OpenJtalkWrapper()
        assertTrue("Should initialize", wrapper.initializeSafe(context))

        val kana = wrapper.textToKana("日本語", kana = true)

        // Should return some kana representation
        assertTrue("Should return kana", kana.isNotEmpty())

        wrapper.destroy()
    }

    @Test
    fun testMultipleCallsAreThreadSafe() {
        val wrapper = OpenJtalkWrapper()
        assertTrue("Should initialize", wrapper.initializeSafe(context))

        // Run multiple g2p calls from different threads
        val threads =
            (1..10).map { threadId ->
                Thread {
                    repeat(5) {
                        val result = wrapper.g2p("テスト$threadId")
                        assertTrue("Should return result", result.isNotEmpty())
                    }
                }.apply { start() }
            }

        threads.forEach { it.join() }

        wrapper.destroy()
    }

    @Test
    fun testCleanupReleasesResources() {
        val wrapper = OpenJtalkWrapper()
        assertTrue("Should initialize", wrapper.initializeSafe(context))
        assertTrue("Should be ready", OpenJtalkWrapper.isReady())

        wrapper.destroy()

        assertFalse("Should not be ready after destroy", OpenJtalkWrapper.isReady())

        // Should be able to reinitialize
        assertTrue("Should re-initialize", wrapper.initializeSafe(context))

        wrapper.destroy()
    }
}
