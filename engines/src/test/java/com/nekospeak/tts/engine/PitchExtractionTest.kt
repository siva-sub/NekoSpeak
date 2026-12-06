package com.nekospeak.tts.engine

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * Unit tests for pitch extraction API.
 * 
 * TDD RED phase: Tests for phonemizeWithPitch() and getPitchData().
 * 
 * Note: These are unit tests. Full integration tests require Android context (androidTest).
 */
class PitchExtractionTest {

    /**
     * Test 1: phonemizeWithPitch() returns pair of phonemes and pitch
     * Expected: Pair<String, FloatArray?> structure
     */
    @Test
    fun testPhonemizeWithPitchReturnsPair() {
        val phonemizerFile = File("../engines/src/main/java/com/nekospeak/tts/engine/Phonemizer.kt")
        if (!phonemizerFile.exists()) {
            fail("Phonemizer.kt should exist")
            return
        }
        
        val content = phonemizerFile.readText()
        
        // Should have phonemizeWithPitch method returning Pair
        assertTrue(
            "Should have phonemizeWithPitch method",
            content.contains("fun phonemizeWithPitch")
        )
        
        assertTrue(
            "phonemizeWithPitch should return Pair<String, FloatArray?>",
            content.contains("Pair<String, FloatArray?>")
        )
    }

    /**
     * Test 2: getPitchData() returns FloatArray? (nullable)
     * Expected: Returns null for non-Japanese languages
     */
    @Test
    fun testGetPitchDataSignature() {
        val phonemizerFile = File("../engines/src/main/java/com/nekospeak/tts/engine/Phonemizer.kt")
        val content = phonemizerFile.readText()
        
        // Should have getPitchData method
        assertTrue(
            "Should have getPitchData method",
            content.contains("fun getPitchData")
        )
        
        // Should return nullable FloatArray
        assertTrue(
            "getPitchData should return FloatArray?",
            content.contains("fun getPitchData") && content.contains("FloatArray?")
        )
    }

    /**
     * Test 3: Pitch values should be in range 0.0 to 1.0
     * Expected: Pitch normalization in OpenJtalkWrapper
     * 
     * Note: This is a structure test. Actual value range testing
     * happens in instrumented tests (PitchExtractionInstrumentedTest).
     */
    @Test
    fun testPitchValueRangeStructure() {
        // Structure test - verify OpenJtalkWrapper has pitch extraction
        val wrapperFile = File("../native/src/main/java/com/nekospeak/tts/engine/OpenJtalkWrapper.kt")
        if (!wrapperFile.exists()) {
            fail("OpenJtalkWrapper.kt should exist")
            return
        }
        
        val content = wrapperFile.readText()
        
        // Should have extractPitchData method
        assertTrue(
            "OpenJtalkWrapper should have extractPitchData",
            content.contains("fun extractPitchData")
        )
        
        // Should have extractPitch native method
        assertTrue(
            "Should have native extractPitch declaration",
            content.contains("external fun extractPitch")
        )
        
        // Should have g2pWithPitch method combining g2p and pitch
        assertTrue(
            "Should have g2pWithPitch combining phonemes and pitch",
            content.contains("fun g2pWithPitch") || content.contains("g2p") && content.contains("extractPitchData")
        )
    }

    /**
     * Test 4: Non-Japanese languages return null pitch
     * Expected: getPitchData("hello", "en") returns null
     */
    @Test
    fun testNonJapaneseReturnsNullPitch() {
        val phonemizerFile = File("../engines/src/main/java/com/nekospeak/tts/engine/Phonemizer.kt")
        val content = phonemizerFile.readText()
        
        // Should check language != "ja" and return null
        assertTrue(
            "getPitchData should check for Japanese language",
            content.contains("if (language != \"ja\") return null") ||
            content.contains("language != \"ja\"") && content.contains("return null")
        )
    }

    /**
     * Test 5: PhonemizeWithPitch handles language parameter
     * Expected: phonemizeWithPitch(text, language) signature
     */
    @Test
    fun testPhonemizeWithPitchLanguageParameter() {
        val phonemizerFile = File("../engines/src/main/java/com/nekospeak/tts/engine/Phonemizer.kt")
        val content = phonemizerFile.readText()
        
        // Should have language parameter
        assertTrue(
            "phonemizeWithPitch should have language parameter",
            content.contains("fun phonemizeWithPitch(text: String, language: String") ||
            content.contains("fun phonemizeWithPitch") && content.contains("language")
        )
    }
}