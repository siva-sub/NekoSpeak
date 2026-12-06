package com.nekospeak.tts.engine

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * Unit tests for Japanese Kanji phonemization with OpenJtalkWrapper.
 * 
 * TDD RED phase: Tests for replacing JaG2pNative entirely with OpenJtalkWrapper.
 * These tests should FAIL initially because:
 * - Phonemizer still uses JaG2pNative
 * - JaG2pNative.kt still exists
 * - OpenJtalkWrapper integration not complete
 * 
 * Note: These are unit tests. Full integration tests require Android context (androidTest).
 */
class PhonemizerJapaneseTest {

    /**
     * Test 1: Kanji text produces non-empty IPA output
     * Expected: Japanese Kanji like "日本語" should produce valid IPA phonemes
     */
    @Test
    fun testJapaneseKanjiProducesIpa() {
        // This test structure test - actual phonemization requires Android context
        // We verify the structure exists
        
        val phonemizerFile = File("../engines/src/main/java/com/nekospeak/tts/engine/Phonemizer.kt")
        if (!phonemizerFile.exists()) {
            fail("Phonemizer.kt should exist")
            return
        }
        
        val content = phonemizerFile.readText()
        
        // Should NOT contain JaG2pNative reference
        assertFalse(
            "Phonemizer should NOT reference JaG2pNative",
            content.contains("JaG2pNative")
        )
        
        // SHOULD contain OpenJtalkWrapper
        assertTrue(
            "Phonemizer should reference OpenJtalkWrapper for Japanese",
            content.contains("openJtalkWrapper") || content.contains("OpenJtalkWrapper")
        )
    }

    /**
     * Test 2: JaG2pNative.kt file is DELETED
     * Expected: The file should not exist
     */
    @Test
    fun testJaG2pNativeFileDeleted() {
        val jaG2pFile = File("src/main/java/com/nekospeak/tts/engine/misaki/JaG2pNative.kt")
        
        assertFalse(
            "JaG2pNative.kt should be DELETED (complete refactor to OpenJtalkWrapper)",
            jaG2pFile.exists()
        )
    }

    /**
     * Test 3: OpenJtalkWrapper integration in phonemizeMixedByPrimaryLanguage
     * Expected: Japanese routing uses OpenJtalkWrapper.g2p()
     */
    @Test
    fun testJapaneseRoutingUsesOpenJtalkWrapper() {
        val phonemizerFile = File("../engines/src/main/java/com/nekospeak/tts/engine/Phonemizer.kt")
        val content = phonemizerFile.readText()
        
        // Should have lazy OpenJtalkWrapper initialization
        assertTrue(
            "Should have OpenJtalkWrapper lazy delegate",
            content.contains("private val openJtalkWrapper: OpenJtalkWrapper by lazy")
        )
        
        // Japanese route should call openJtalkWrapper.g2p
        assertTrue(
            "Japanese routing should call openJtalkWrapper.g2p",
            content.contains("openJtalkWrapper.g2p")
        )
        
        // Should have phonemizeWithPitch method for TTS synthesis
        assertTrue(
            "Should have phonemizeWithPitch method for pitch extraction",
            content.contains("fun phonemizeWithPitch")
        )
    }

    /**
     * Test 4: No dual code paths for Japanese
     * Expected: Single code path using OpenJtalkWrapper
     */
    @Test
    fun testNoDualCodePathsForJapanese() {
        val phonemizerFile = File("../engines/src/main/java/com/nekospeak/tts/engine/Phonemizer.kt")
        val content = phonemizerFile.readText()
        
        // Count references to Japanese G2P - should only be OpenJtalkWrapper
        val jaG2pReferences = Regex("jaG2pNative").findAll(content).count()
        val openJtalkReferences = Regex("openJtalkWrapper").findAll(content).count()
        
        assertEquals(
            "Should have zero JaG2pNative references",
            0,
            jaG2pReferences
        )
        
        assertTrue(
            "Should have at least one OpenJtalkWrapper reference",
            openJtalkReferences > 0
        )
    }

    /**
     * Test 5: Import statement cleanup
     * Expected: JaG2pNative import should be removed
     */
    @Test
    fun testNoJaG2pNativeImport() {
        val phonemizerFile = File("../engines/src/main/java/com/nekospeak/tts/engine/Phonemizer.kt")
        val content = phonemizerFile.readText()
        
        assertFalse(
            "Should not import JaG2pNative",
            content.contains("import com.nekospeak.tts.engine.misaki.JaG2pNative")
        )
    }

    /**
     * Test 6: Fallback to eSpeak on OpenJtalk failure
     * Expected: Code should handle OpenJtalk initialization failure gracefully
     */
    @Test
    fun testFallbackToEspeakOnError() {
        val phonemizerFile = File("../engines/src/main/java/com/nekospeak/tts/engine/Phonemizer.kt")
        val content = phonemizerFile.readText()
        
        // Should have fallback handling
        assertTrue(
            "Should have graceful fallback handling",
            content.contains("espeakPhonemize") || content.contains("eSpeak") || content.contains("espeak")
        )
        
        // Should handle OpenJtalkWrapper initialization failure
        assertTrue(
            "Should check OpenJtalk initialization in lazy delegate",
            content.contains("initializeSafe")
        )
    }

    /**
     * Test 7: getPitchData method exists
     * Expected: Public method for pitch extraction
     */
    @Test
    fun testGetPitchDataMethodExists() {
        val phonemizerFile = File("../engines/src/main/java/com/nekospeak/tts/engine/Phonemizer.kt")
        val content = phonemizerFile.readText()
        
        assertTrue(
            "Should have getPitchData method for Japanese TTS",
            content.contains("fun getPitchData")
        )
        
        // Should return FloatArray? (nullable)
        assertTrue(
            "getPitchData should return nullable FloatArray",
            content.contains("fun getPitchData") && content.contains("FloatArray?")
        )
    }
}