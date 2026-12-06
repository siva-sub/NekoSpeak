package com.nekospeak.tts.engine

import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test

/** A single stock reader connection stays open as it would for a chapter. No global settings writes. */
class SystemSpeechRateTest {
    @Test fun readerRateChangesAudioDurationAcrossRepeatedParagraphs() {
        val inst = InstrumentationRegistry.getInstrumentation(); val ctx = inst.targetContext
        val engine = InstrumentationRegistry.getArguments().getString("readerEngine") ?: ctx.packageName
        val init = CountDownLatch(1); val state = AtomicInteger(-1)
        val tts = TextToSpeech(ctx,{ state.set(it); init.countDown() },engine)
        val file = File.createTempFile("reader-rate-", ".wav",ctx.cacheDir)
        try {
            assertTrue(init.await(30,TimeUnit.SECONDS)); assertEquals(0,state.get())
            assertTrue(tts.setLanguage(Locale.getDefault()) >= 0)
            val durations = mutableMapOf<Float, MutableList<Double>>()
            for ((i,rate) in listOf(1f,1.4f,1.4f,1f).withIndex()) {
                val id = "paragraph-$i"; val terminal = AtomicInteger(-1); val done = CountDownLatch(1)
                val submitted = SystemClock.elapsedRealtime(); val first = java.util.concurrent.atomic.AtomicLong(-1)
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String) = Unit
                    override fun onAudioAvailable(utteranceId:String,audio:ByteArray) { if(utteranceId==id && audio.any { it != 0.toByte() }) first.compareAndSet(-1,SystemClock.elapsedRealtime()-submitted) }
                    override fun onDone(utteranceId:String) { if(utteranceId==id) { terminal.set(0); done.countDown() } }
                    @Deprecated("legacy") override fun onError(utteranceId:String) { if(utteranceId==id) done.countDown() }
                })
                assertEquals(0,tts.setSpeechRate(rate))
                assertEquals(0,tts.synthesizeToFile("The red kite flew over the garden on a sunny afternoon.",Bundle(),file,id))
                assertTrue(done.await(60,TimeUnit.SECONDS)); assertEquals(0,terminal.get()); assertTrue(first.get() >= 0)
                val wav = file.readBytes(); val b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
                assertEquals("RIFF",String(wav,0,4,Charsets.US_ASCII)); assertEquals("data",String(wav,36,4,Charsets.US_ASCII))
                val duration = b.getInt(40).toDouble()/b.getInt(28); assertTrue(duration > 0)
                durations.getOrPut(rate) { mutableListOf() }.add(duration)
                val measurement = "i=$i rate=$rate sr=${b.getInt(24)} audioSeconds=$duration firstPcmMs=${first.get()} completionMs=${SystemClock.elapsedRealtime()-submitted}"
                inst.sendStatus(0, Bundle().apply { putString("stream", "\n$measurement\n") })
            }
            assertTrue("rate must change actual audio duration: $durations",durations.getValue(1.4f).average() < durations.getValue(1f).average()*0.95)
        } finally { tts.shutdown(); file.delete() }
    }
}
