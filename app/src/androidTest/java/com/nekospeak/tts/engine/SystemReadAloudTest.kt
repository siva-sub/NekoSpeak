package com.nekospeak.tts.engine

import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Public reader API only: no NekoSpeak model or voice extras and no global Settings writes. */
class SystemReadAloudTest {
    @Test fun stockReaderSetsLanguageSelectsVoiceAndReadsQueue() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val named = args.getString("readerEngine")
        val expected = named ?: inst.targetContext.packageName
        val init = CountDownLatch(1); val status = AtomicInteger(-1)
        val listener = TextToSpeech.OnInitListener { status.set(it); init.countDown() }
        val tts = if (args.getString("useSystemDefault") == "true") TextToSpeech(inst.targetContext,listener)
            else TextToSpeech(inst.targetContext,listener,expected)
        try {
            assertTrue(init.await(30,TimeUnit.SECONDS)); assertEquals(0,status.get())
            if (args.getString("useSystemDefault") == "true") assertEquals(expected,tts.defaultEngine)
            val locale = args.getString("readerLocale")?.let(Locale::forLanguageTag) ?: Locale.getDefault()
            val actual = tts.setLanguage(locale)
            assertTrue("setLanguage($locale) returned $actual",actual >= TextToSpeech.LANG_AVAILABLE)
            val voice = requireNotNull(tts.voice); assertTrue(tts.voices.any { it.name == voice.name })
            args.getString("qaVoice")?.let { assertEquals("Reader must keep chosen speaker",it,voice.name) }
            args.getString("qaVoices")?.let { assertEquals("Cold preset count",it.toInt(),tts.voices.size) }
            assertEquals("setVoice(${voice.name})", TextToSpeech.SUCCESS,tts.setVoice(voice))
            val order = java.util.concurrent.CopyOnWriteArrayList<String>()
            val latch = CountDownLatch(2); val audio = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
            val first = java.util.concurrent.ConcurrentHashMap<String,Long>(); val start = SystemClock.elapsedRealtime()
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) {}
                override fun onAudioAvailable(id:String,pcm:ByteArray) { if(pcm.any { it != 0.toByte() }) { audio.add(id); first.putIfAbsent(id,SystemClock.elapsedRealtime()-start) } }
                override fun onDone(id:String) { order.add(id); latch.countDown() }
                @Deprecated("Legacy") override fun onError(id:String) { order.add("error:$id"); latch.countDown() }
            })
            assertEquals(0,tts.setSpeechRate(1.0f))
            val paragraphs = com.nekospeak.tts.data.IndicSamples.byLanguage[locale.language]?.trimEnd('.','।')?.split(Regex("""[।.]\s+"""))
            assertEquals(0,tts.speak(paragraphs?.firstOrNull() ?: "A red kite in the sky.",TextToSpeech.QUEUE_FLUSH,Bundle(),"one"))
            assertEquals(0,tts.speak(paragraphs?.lastOrNull() ?: "The reader continues.",TextToSpeech.QUEUE_ADD,Bundle(),"two"))
            assertTrue("Queued completion: $order",latch.await(60,TimeUnit.SECONDS))
            assertEquals(listOf("one","two"),order.toList()); assertEquals(order.toSet(),audio.toSet())
            val result = "engine=$expected voice=${voice.name} locale=$locale firstPcmMs=${first["one"]} finishedMs=${SystemClock.elapsedRealtime()-start}"
            inst.sendStatus(0, Bundle().apply { putString("stream", "\n$result\n") })
        } finally { tts.shutdown() }
    }
}
