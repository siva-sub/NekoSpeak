package com.nekospeak.tts.engine

import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test for phonemization latency across all supported languages.
 *
 * TEST-04: All languages must complete phonemization in <50ms for 100-character sentences.
 *
 * This test validates that the G2P (Grapheme-to-Phoneme) systems for all six supported
 * languages meet the real-time performance requirements for text-to-speech synthesis.
 * The <50ms target ensures smooth audio generation without noticeable lag.
 *
 * Languages tested:
 * - Japanese (ja): Open JTalk G2P with NAIST-JDIC dictionary
 * - English (en): eSpeak-NG phonemizer with CMU dictionary fallback
 * - Korean (ko): KoG2P (faithful misaki g2pkc port), jamo output via KoJamoIpa
 * - Chinese (zh): ZhG2P (faithful misaki port) with jieba segmentation and pypinyin-to-IPA
 * - Vietnamese (vi): ViG2pNative with tone-aware phonemization
 * - Hebrew (he): HeG2P (faithful misaki port), phonikud-derived tables
 *
 * Test Types:
 * - HundredCharLatency: Measures steady-state performance after warmup
 *                       Target: <50ms average over 10 iterations
 * - FirstCallLatency: Measures initialization + first phonemization
 *                     Target: <500ms (includes lazy engine loading)
 *
 * Test Pattern (from JapaneseLatencyTest.kt):
 * 1. Warm up: Single phonemize call to ensure engines are loaded
 * 2. Measure: 10 iterations with System.nanoTime() precision
 * 3. Assert: Average <50ms for steady-state, <500ms for first call
 * 4. Log: Results via Log.d() for debugging
 *
 * Success Criteria:
 * - All 12 tests pass (2 per language)
 * - Average latency <50ms for 100-char texts
 * - First call latency <500ms (includes lazy init)
 */
@RunWith(AndroidJUnit4::class)
class LanguageLatencyTest {
    private lateinit var context: Context
    private lateinit var phonemizer: Phonemizer

    companion object {
        private const val TAG = "LanguageLatency"
        private const val ITERATIONS = 10
        private const val TIMEOUT_MS = 50L
        private const val FIRST_CALL_TIMEOUT_MS = 500L

        // Test texts (~100 chars each) - designed to test typical use cases
        val TEST_TEXTS =
            mapOf(
                "ja" to "日本語のテキスト読み上げテストです。" +
                    "この文は百文字以上の長さがあります。" +
                    "音声合成の性能を測定するために使用します。",
                "en" to "This is a performance test for English phonemization. " +
                    "The text should be approximately one hundred characters long " +
                    "to match the Japanese test case.",
                "ko" to "안녕하세요, 한국어 텍스트 읽기 테스트입니다. " +
                    "이 문장은 백 글자 이상의 길이가 있으며 " +
                    "음성 합성 성능을 측정합니다.",
                "zh" to "这是中文文本朗读测试。这个句子有一百多个字符的长度。" +
                    "用于测量语音合成的性能表现。请确保所有语言都能顺利完成。",
                "vi" to "Đây là bài kiểm tra hiệu suất cho việc chuyển đổi " +
                    "văn bản tiếng Việt thành âm thanh. Đoạn văn này có độ dài " +
                    "khoảng một trăm ký tự.",
                "he" to "זהו מבחן ביצועים להמרת טקסט עברי לדיבור. " +
                    "הטקסט צריך להיות באורך של כמאה תווים " +
                    "כדי להתאים למקרה המבחן.",
            )
    }

    @Before
    fun setup() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        phonemizer = Phonemizer(context)
        runBlocking { phonemizer.load() }
    }

    // ========== Japanese ==========

    @Test
    fun testJapaneseHundredCharLatency() {
        testLanguageLatency("ja")
    }

    @Test
    fun testJapaneseFirstCallLatency() {
        testFirstCallLatency("ja")
    }

    // ========== English ==========

    @Test
    fun testEnglishHundredCharLatency() {
        testLanguageLatency("en")
    }

    @Test
    fun testEnglishFirstCallLatency() {
        testFirstCallLatency("en")
    }

    // ========== Korean ==========

    @Test
    fun testKoreanHundredCharLatency() {
        testLanguageLatency("ko")
    }

    @Test
    fun testKoreanFirstCallLatency() {
        testFirstCallLatency("ko")
    }

    // ========== Chinese ==========

    @Test
    fun testChineseHundredCharLatency() {
        testLanguageLatency("zh")
    }

    @Test
    fun testChineseFirstCallLatency() {
        testFirstCallLatency("zh")
    }

    // ========== Vietnamese ==========

    @Test
    fun testVietnameseHundredCharLatency() {
        testLanguageLatency("vi")
    }

    @Test
    fun testVietnameseFirstCallLatency() {
        testFirstCallLatency("vi")
    }

    // ========== Hebrew ==========

    @Test
    fun testHebrewHundredCharLatency() {
        testLanguageLatency("he")
    }

    @Test
    fun testHebrewFirstCallLatency() {
        testFirstCallLatency("he")
    }

    // ========== Helper Methods ==========

    private fun testLanguageLatency(lang: String) {
        val text = TEST_TEXTS[lang] ?: return

        // Warm up
        phonemizer.phonemize(text, lang)

        // Measure
        val times = mutableListOf<Long>()
        repeat(ITERATIONS) {
            val start = System.nanoTime()
            phonemizer.phonemize(text, lang)
            val elapsed = (System.nanoTime() - start) / 1_000_000
            times.add(elapsed)
        }

        val avgTime = times.average()
        val maxTime = times.maxOrNull() ?: 0L

        Log.d(TAG, "$lang: avg=${avgTime}ms, max=${maxTime}ms")

        assertTrue(
            "$lang phonemization should be <${TIMEOUT_MS}ms (avg: ${avgTime}ms)",
            avgTime < TIMEOUT_MS.toDouble(),
        )
    }

    private fun testFirstCallLatency(lang: String) {
        val text = TEST_TEXTS[lang]?.take(50) ?: return

        // Create fresh phonemizer
        val freshPhonemizer = Phonemizer(context)

        val start = System.nanoTime()
        runBlocking { freshPhonemizer.load() }
        val result = freshPhonemizer.phonemize(text, lang)
        val elapsed = (System.nanoTime() - start) / 1_000_000

        Log.d(TAG, "$lang first call: ${elapsed}ms")

        assertTrue("$lang should produce output", result.isNotBlank())
        assertTrue(
            "$lang first call should be <${FIRST_CALL_TIMEOUT_MS}ms (was ${elapsed}ms)",
            elapsed < FIRST_CALL_TIMEOUT_MS,
        )
    }
}
