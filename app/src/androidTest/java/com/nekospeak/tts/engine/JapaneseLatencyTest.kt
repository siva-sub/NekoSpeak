package com.nekospeak.tts.engine

import android.content.Context
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test for Japanese phonemization latency.
 * 
 * JPN-06: Japanese phonemization must complete in <50ms for 100-character sentences.
 * 
 * Tests:
 * - 100-character Japanese <50ms average
 * - 50-character Japanese <25ms
 * - First call (with lazy init) <500ms
 * - Subsequent calls <10ms
 * - Pitch extraction overhead <60ms
 */
@RunWith(AndroidJUnit4::class)
class JapaneseLatencyTest {
    
    private lateinit var context: Context
    private lateinit var phonemizer: Phonemizer
    
    @Before
    fun setup() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        phonemizer = Phonemizer(context)
        runBlocking { phonemizer.load() }
    }
    
    @Test
    fun testHundredCharacterLatency() {
        // JPN-06: Japanese phonemization < 50ms for 100-char sentences
        val longJapaneseText = "日本語のテキスト読み上げテストです。" +
            "この文は百文字以上の長さがあります。" +
            "音声合成の性能を測定するために使用します。" +
            "ピッチアクセントも正しく抽出できることを確認します。"
        
        val iterations = 10
        val times = mutableListOf<Long>()
        
        // Warm up
        phonemizer.phonemize(longJapaneseText, "ja")
        
        // Measure
        repeat(iterations) {
            val start = System.nanoTime()
            val result = phonemizer.phonemize(longJapaneseText, "ja")
            val elapsed = (System.nanoTime() - start) / 1_000_000 // ms
            
            assertTrue("Should produce output", result.isNotBlank())
            times.add(elapsed)
        }
        
        val avgTime = times.average()
        val maxTime = times.maxOrNull() ?: 0L
        
        Log.d("JapaneseLatencyTest", "Avg: ${avgTime}ms, Max: ${maxTime}ms")
        
        assertTrue(
            "100-char Japanese phonemization should be <50ms (avg: ${avgTime}ms)",
            avgTime < 50.0
        )
    }
    
    @Test
    fun testFiftyCharacterLatency() {
        val mediumText = "日本語のテキスト読み上げテストです。" +
            "この文は五十文字程度の長さがあります。"
        
        // Warm up
        phonemizer.phonemize(mediumText, "ja")
        
        val start = System.nanoTime()
        val result = phonemizer.phonemize(mediumText, "ja")
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce output", result.isNotBlank())
        assertTrue(
            "50-char Japanese phonemization should be <25ms (was ${elapsed}ms)",
            elapsed < 25L
        )
    }
    
    @Test
    fun testFirstCallLatency() {
        // Create fresh phonemizer to test lazy initialization
        val freshPhonemizer = Phonemizer(context)
        
        val start = System.nanoTime()
        runBlocking { freshPhonemizer.load() }
        val result = freshPhonemizer.phonemize("テスト", "ja")
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce output", result.isNotBlank())
        // First call includes dictionary extraction and Open JTalk initialization
        // Allow up to 500ms for first call (dictionary extraction is one-time)
        assertTrue(
            "First call should complete in <500ms (was ${elapsed}ms)",
            elapsed < 500L
        )
    }
    
    @Test
    fun testSubsequentCallsAreFast() {
        val text = "日本語テスト"
        
        // First call (warm up)
        phonemizer.phonemize(text, "ja")
        
        // Subsequent calls should be fast
        val times = (1..5).map {
            val start = System.nanoTime()
            phonemizer.phonemize(text, "ja")
            (System.nanoTime() - start) / 1_000_000
        }
        
        val avgTime = times.average()
        assertTrue(
            "Subsequent calls should be <10ms (avg: ${avgTime}ms)",
            avgTime < 10.0
        )
    }
    
    @Test
    fun testPitchExtractionLatency() {
        val text = "日本語のピッチアクセント"
        
        // Warm up
        phonemizer.phonemizeWithPitch(text, "ja")
        
        val times = (1..10).map {
            val start = System.nanoTime()
            val (phonemes, pitch) = phonemizer.phonemizeWithPitch(text, "ja")
            (System.nanoTime() - start) / 1_000_000
        }
        
        val avgTime = times.average()
        assertTrue(
            "Pitch extraction should not add significant overhead (avg: ${avgTime}ms)",
            avgTime < 60.0  // Slightly higher than phonemize alone
        )
    }
}