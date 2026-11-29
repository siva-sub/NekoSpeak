package com.nekospeak.tts.engine

import org.junit.Test
import org.junit.Assert.*

/**
 * Unit tests for OpenJtalkWrapper.
 * 
 * Note: These tests verify class structure and method signatures.
 * Full functionality requires:
 * 1. libopenjtalk.so native library
 * 2. Open JTalk dictionary (open_jtalk_dic)
 * 3. Android instrumented test environment
 */
class OpenJtalkWrapperTest {

    @Test
    fun `test companion object exists`() {
        // Verify companion object with static-like methods
        val isLoaded = OpenJtalkWrapper.isLibraryLoaded()
        // Will be false in unit tests (no native library)
        assertFalse("isLibraryLoaded should be false in unit tests", isLoaded)
    }

    @Test
    fun `test isReady returns false before initialization`() {
        // In unit tests, library won't be loaded
        val ready = OpenJtalkWrapper.isReady()
        assertFalse("isReady should be false without library", ready)
    }

    @Test
    fun `test native method signatures exist`() {
        // Verify that native method declarations compile
        // This test passes if the class compiles successfully
        val wrapper = OpenJtalkWrapper()
        assertNotNull("Wrapper instance should be created", wrapper)
    }

    @Test
    fun `test g2p returns empty array when not initialized`() {
        val wrapper = OpenJtalkWrapper()
        val result = wrapper.g2p("日本語")
        assertEquals("Should return empty array when not initialized", 0, result.size)
    }

    @Test
    fun `test extractPitchData returns empty array when not initialized`() {
        val wrapper = OpenJtalkWrapper()
        val result = wrapper.extractPitchData(emptyArray())
        assertEquals("Should return empty float array", 0, result.size)
    }

    @Test
    fun `test textToKana returns empty when not initialized`() {
        val wrapper = OpenJtalkWrapper()
        val result = wrapper.textToKana("日本語", true)
        assertEquals("Should return empty string when not initialized", "", result)
    }

    @Test
    fun `test g2pWithPitch returns pair of empties when not initialized`() {
        val wrapper = OpenJtalkWrapper()
        val (labels, pitch) = wrapper.g2pWithPitch("テスト")
        assertEquals("Labels should be empty", 0, labels.size)
        assertEquals("Pitch should be empty", 0, pitch.size)
    }
}