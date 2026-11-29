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
import java.io.File

/**
 * End-to-end synthesis validation for all languages.
 * TEST-04: Voice synthesis working correctly in production conditions.
 * 
 * Tests:
 * - Phonemization accuracy for all 6 languages (<50ms latency)
 * - TTS synthesis with one engine per language (skip if models missing)
 * 
 * Engine coverage:
 * - Japanese: KokoroEngine
 * - English: PiperEngine  
 * - Korean: KokoroEngine
 * - Chinese: KokoroEngine (Kitten variant)
 * - Vietnamese: PiperEngine
 * - Hebrew: PiperEngine
 */
@RunWith(AndroidJUnit4::class)
class TtsEngineIntegrationTest {
    
    companion object {
        private const val TAG = "TtsEngineIntegration"
        private const val PHONEMIZATION_TIMEOUT_MS = 50L // Per language requirement
        
        // Engine load time targets (documented in plan)
        private const val KOKORO_LOAD_TIME_MS = 200L
        private const val PIPER_LOAD_TIME_MS = 150L
        private const val POCKET_LOAD_TIME_MS = 100L
    }
    
    private lateinit var context: Context
    private lateinit var phonemizer: Phonemizer
    
    @Before
    fun setup() = runBlocking {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        phonemizer = Phonemizer(context)
        phonemizer.load()
    }
    
    // ========== Phonemization Tests (All Languages) ==========
    
    @Test
    fun testJapanesePhonemization() = runBlocking {
        val text = "こんにちは、日本語のテストです。"
        val start = System.nanoTime()
        val phonemes = phonemizer.phonemize(text, "ja")
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce phonemes for Japanese", phonemes.isNotBlank())
        assertTrue("Japanese phonemization <50ms (was ${elapsed}ms)", elapsed < PHONEMIZATION_TIMEOUT_MS)
        Log.d(TAG, "ja: ${elapsed}ms, phonemes: ${phonemes.take(30)}...")
    }
    
    @Test
    fun testEnglishPhonemization() = runBlocking {
        val text = "Hello, this is a test of English phonemization."
        val start = System.nanoTime()
        val phonemes = phonemizer.phonemize(text, "en-us")
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce phonemes for English", phonemes.isNotBlank())
        assertTrue("English phonemization <50ms (was ${elapsed}ms)", elapsed < PHONEMIZATION_TIMEOUT_MS)
        Log.d(TAG, "en-us: ${elapsed}ms, phonemes: ${phonemes.take(30)}...")
    }
    
    @Test
    fun testKoreanPhonemization() = runBlocking {
        val text = "안녕하세요, 한국어 테스트입니다."
        val start = System.nanoTime()
        val phonemes = phonemizer.phonemize(text, "ko")
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce phonemes for Korean", phonemes.isNotBlank())
        assertTrue("Korean phonemization <50ms (was ${elapsed}ms)", elapsed < PHONEMIZATION_TIMEOUT_MS)
        Log.d(TAG, "ko: ${elapsed}ms, phonemes: ${phonemes.take(30)}...")
    }
    
    @Test
    fun testChinesePhonemization() = runBlocking {
        val text = "你好，这是中文测试。"
        val start = System.nanoTime()
        val phonemes = phonemizer.phonemize(text, "zh")
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce phonemes for Chinese", phonemes.isNotBlank())
        assertTrue("Chinese phonemization <50ms (was ${elapsed}ms)", elapsed < PHONEMIZATION_TIMEOUT_MS)
        Log.d(TAG, "zh: ${elapsed}ms, phonemes: ${phonemes.take(30)}...")
    }
    
    @Test
    fun testVietnamesePhonemization() = runBlocking {
        val text = "Xin chào, đây là bài kiểm tra tiếng Việt."
        val start = System.nanoTime()
        val phonemes = phonemizer.phonemize(text, "vi")
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce phonemes for Vietnamese", phonemes.isNotBlank())
        assertTrue("Vietnamese phonemization <50ms (was ${elapsed}ms)", elapsed < PHONEMIZATION_TIMEOUT_MS)
        Log.d(TAG, "vi: ${elapsed}ms, phonemes: ${phonemes.take(30)}...")
    }
    
    @Test
    fun testHebrewPhonemization() = runBlocking {
        val text = "שלום, זהו בדיקה בעברית."
        val start = System.nanoTime()
        val phonemes = phonemizer.phonemize(text, "he")
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce phonemes for Hebrew", phonemes.isNotBlank())
        assertTrue("Hebrew phonemization <50ms (was ${elapsed}ms)", elapsed < PHONEMIZATION_TIMEOUT_MS)
        Log.d(TAG, "he: ${elapsed}ms, phonemes: ${phonemes.take(30)}...")
    }
    
    // ========== Synthesis Tests (One Engine Per Language) ==========
    // Tests skip gracefully if TTS models are missing (CI-friendly)
    
    @Test
    fun testJapaneseSynthesisWithKokoro() = runBlocking {
        // Check model exists, skip if not present
        val modelFile = File(context.filesDir, "kokoro-v1.0.int8.onnx")
        if (!modelFile.exists()) {
            Log.w(TAG, "Kokoro model not found, skipping Japanese synthesis test")
            return@runBlocking
        }
        
        val engine = KokoroEngine(context)
        val initialized = engine.initialize()
        assertTrue("Kokoro should initialize", initialized)
        
        val audioChunks = mutableListOf<FloatArray>()
        val start = System.nanoTime()
        engine.generate("テスト", voice = "ja_JP-std", callback = { audioChunks.add(it) })
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce audio", audioChunks.isNotEmpty())
        assertTrue("Audio has samples", audioChunks.sumOf { it.size } > 1000)
        Log.d(TAG, "Japanese synthesis: ${elapsed}ms, samples: ${audioChunks.sumOf { it.size }}")
        
        engine.release()
    }
    
    @Test
    fun testEnglishSynthesisWithPiper() = runBlocking {
        // Check model exists, skip if not present
        val modelFile = File(context.filesDir, "piper/en_US-amy-low.onnx")
        if (!modelFile.exists()) {
            Log.w(TAG, "Piper model not found, skipping English synthesis test")
            return@runBlocking
        }
        
        val engine = com.nekospeak.tts.engine.piper.PiperEngine(context, "en_US-amy-low")
        val initialized = engine.initialize()
        assertTrue("Piper should initialize", initialized)
        
        val audioChunks = mutableListOf<FloatArray>()
        val start = System.nanoTime()
        engine.generate("Test synthesis", callback = { audioChunks.add(it) })
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce audio", audioChunks.isNotEmpty())
        assertTrue("Audio has samples", audioChunks.sumOf { it.size } > 1000)
        Log.d(TAG, "English synthesis: ${elapsed}ms, samples: ${audioChunks.sumOf { it.size }}")
        
        engine.release()
    }
    
    @Test
    fun testKoreanSynthesisWithKokoro() = runBlocking {
        // Korean uses Kokoro with Korean model
        val modelFile = File(context.filesDir, "kokoro-v1.0.int8.onnx")
        if (!modelFile.exists()) {
            Log.w(TAG, "Kokoro model not found, skipping Korean synthesis test")
            return@runBlocking
        }
        
        val engine = KokoroEngine(context)
        val initialized = engine.initialize()
        assertTrue("Kokoro should initialize", initialized)
        
        val audioChunks = mutableListOf<FloatArray>()
        val start = System.nanoTime()
        engine.generate("안녕하세요", voice = "ko_KR-std", callback = { audioChunks.add(it) })
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce audio", audioChunks.isNotEmpty())
        assertTrue("Audio has samples", audioChunks.sumOf { it.size } > 1000)
        Log.d(TAG, "Korean synthesis: ${elapsed}ms, samples: ${audioChunks.sumOf { it.size }}")
        
        engine.release()
    }
    
    @Test
    fun testChineseSynthesisWithKokoro() = runBlocking {
        // Chinese uses Kokoro/Kitten model
        val modelFile = File(context.filesDir, "kokoro-v1.0.int8.onnx")
        if (!modelFile.exists()) {
            Log.w(TAG, "Kokoro model not found, skipping Chinese synthesis test")
            return@runBlocking
        }
        
        val engine = KokoroEngine(context)
        val initialized = engine.initialize()
        assertTrue("Kokoro should initialize", initialized)
        
        val audioChunks = mutableListOf<FloatArray>()
        val start = System.nanoTime()
        engine.generate("你好", voice = "zh_CN-std", callback = { audioChunks.add(it) })
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce audio", audioChunks.isNotEmpty())
        assertTrue("Audio has samples", audioChunks.sumOf { it.size } > 1000)
        Log.d(TAG, "Chinese synthesis: ${elapsed}ms, samples: ${audioChunks.sumOf { it.size }}")
        
        engine.release()
    }
    
    @Test
    fun testVietnameseSynthesisWithPiper() = runBlocking {
        // Check Piper model for Vietnamese
        val modelFile = File(context.filesDir, "piper/vi_VN-vivos-low.onnx")
        if (!modelFile.exists()) {
            Log.w(TAG, "Piper Vietnamese model not found, skipping synthesis test")
            return@runBlocking
        }
        
        val engine = com.nekospeak.tts.engine.piper.PiperEngine(context, "vi_VN-vivos-low")
        val initialized = engine.initialize()
        assertTrue("Piper should initialize", initialized)
        
        val audioChunks = mutableListOf<FloatArray>()
        val start = System.nanoTime()
        engine.generate("Xin chào", callback = { audioChunks.add(it) })
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce audio", audioChunks.isNotEmpty())
        assertTrue("Audio has samples", audioChunks.sumOf { it.size } > 1000)
        Log.d(TAG, "Vietnamese synthesis: ${elapsed}ms, samples: ${audioChunks.sumOf { it.size }}")
        
        engine.release()
    }
    
    @Test
    fun testHebrewSynthesisWithPiper() = runBlocking {
        // Check Piper model for Hebrew
        val modelFile = File(context.filesDir, "piper/he_IL-narayan-low.onnx")
        if (!modelFile.exists()) {
            Log.w(TAG, "Piper Hebrew model not found, skipping synthesis test")
            return@runBlocking
        }
        
        val engine = com.nekospeak.tts.engine.piper.PiperEngine(context, "he_IL-narayan-low")
        val initialized = engine.initialize()
        assertTrue("Piper should initialize", initialized)
        
        val audioChunks = mutableListOf<FloatArray>()
        val start = System.nanoTime()
        engine.generate("שלום", callback = { audioChunks.add(it) })
        val elapsed = (System.nanoTime() - start) / 1_000_000
        
        assertTrue("Should produce audio", audioChunks.isNotEmpty())
        assertTrue("Audio has samples", audioChunks.sumOf { it.size } > 1000)
        Log.d(TAG, "Hebrew synthesis: ${elapsed}ms, samples: ${audioChunks.sumOf { it.size }}")
        
        engine.release()
    }
}