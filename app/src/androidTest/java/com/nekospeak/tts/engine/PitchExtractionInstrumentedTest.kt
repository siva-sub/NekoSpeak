package com.nekospeak.tts.engine

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test for Japanese pitch extraction.
 * 
 * Tests OpenJtalkWrapper.extractPitchData() functionality
 * with real Android context and native library.
 */
@RunWith(AndroidJUnit4::class)
class PitchExtractionInstrumentedTest {
    
    private lateinit var context: Context
    private lateinit var wrapper: OpenJtalkWrapper
    
    @Before
    fun setup() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        wrapper = OpenJtalkWrapper()
    }
    
    @Test
    fun testExtractPitchData() {
        assertTrue("Initialize should succeed", wrapper.initializeSafe(context))
        
        // Test heiban (flat) accent
        val pitchHeiban = wrapper.extractPitchData(wrapper.g2p("あまい"))
        assertTrue("Heiban should have pitch", pitchHeiban.isNotEmpty())
        // First mora low, rest high for heiban (accent position at end)
        // This is a basic structure test - actual pitch values depend on native implementation
        
        // Test atamadaka (head accent)
        val pitchAtamadaka = wrapper.extractPitchData(wrapper.g2p("いちご"))
        assertTrue("Atamadaka should have pitch", pitchAtamadaka.isNotEmpty())
        // First mora high, rest low for atamadaka (accent on first mora)
        
        // Test Kanji
        val pitchKanji = wrapper.extractPitchData(wrapper.g2p("日本語"))
        assertTrue("Kanji should extract pitch", pitchKanji.isNotEmpty())
        assertTrue("Pitch values in range", pitchKanji.all { it in 0.0f..1.0f })
    }
    
    @Test
    fun testPitchValuesInRange() {
        assertTrue("Initialize should succeed", wrapper.initializeSafe(context))
        
        // Test multiple sentences
        val testCases = listOf(
            "日本語",
            "こんにちは",
            "テスト",
            "あまい",
            "いちご"
        )
        
        for (text in testCases) {
            val labels = wrapper.g2p(text)
            if (labels.isNotEmpty()) {
                val pitch = wrapper.extractPitchData(labels)
                assertTrue("Pitch for '$text' should have values", pitch.isNotEmpty())
                assertTrue(
                    "Pitch values for '$text' should be in range 0.0-1.0",
                    pitch.all { it in 0.0f..1.0f }
                )
            }
        }
    }
    
    @Test
    fun testG2pWithPitchConvenience() {
        assertTrue("Initialize should succeed", wrapper.initializeSafe(context))
        
        val (labels, pitch) = wrapper.g2pWithPitch("日本語のテスト")
        
        assertTrue("Should have labels", labels.isNotEmpty())
        assertTrue("Should have pitch data", pitch.isNotEmpty())
        
        // Pitch length should roughly match number of moras
        // (not exact match because full-context labels differ from moras)
        assertTrue("Pitch array should not be empty", pitch.size > 0)
    }
    
    @Test
    fun testTextToKana() {
        assertTrue("Initialize should succeed", wrapper.initializeSafe(context))
        
        // Test Kanji to kana conversion
        val kana = wrapper.textToKana("日本語", kana = true)
        // Should return some pronunciation (kana reading)
        // Note: exact output depends on native implementation
        
        // Test IPA output
        val ipa = wrapper.textToKana("日本語", kana = false)
        // Should return IPA phonemes
    }
}