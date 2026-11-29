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
class ReaderLatencyBenchmark {
    @Test fun measureFirstAndWarmRequests() {
        val inst = InstrumentationRegistry.getInstrumentation(); val ctx = inst.targetContext
        val engine = InstrumentationRegistry.getArguments().getString("readerEngine") ?: ctx.packageName
        val args = InstrumentationRegistry.getArguments()
        require(ctx.packageName.endsWith(".handsetqa"))
        val store = ctx.getSharedPreferences("nekospeak_prefs",0)
        val model = requireNotNull(args.getString("qaModel")); val voice = requireNotNull(args.getString("qaVoice"))
        val oldModel = store.getString("current_model",null); val oldVoice = store.getString("current_voice",null)
        check(store.edit().putString("current_model",model).putString("current_voice",voice).commit())
        val initStart = SystemClock.elapsedRealtime()
        val init = CountDownLatch(1); val state = AtomicInteger(-1)
        val tts = TextToSpeech(ctx,{ state.set(it); init.countDown() },engine)
        val file = File.createTempFile("reader-rate-", ".wav",ctx.cacheDir)
        try {
            assertTrue(init.await(30,TimeUnit.SECONDS)); assertEquals(0,state.get())
            assertTrue(tts.setLanguage(Locale.getDefault()) >= 0)
            val bindMs = SystemClock.elapsedRealtime()-initStart
            val discoveryStart = SystemClock.elapsedRealtime(); val available = tts.voices
            val selected = available.single { it.name == voice }; val discoveryMs = SystemClock.elapsedRealtime()-discoveryStart
            assertEquals(0,tts.setVoice(selected)); assertEquals(voice,tts.voice.name)
            inst.sendStatus(0,Bundle().apply {putString("stream", "\nmodel=$model voice=$voice bindAndLanguageMs=$bindMs discoveryMs=$discoveryMs inventory=${available.size}\n")})
            for ((i,rate) in listOf(1f,1f,1f,1f).withIndex()) {
                val id = "paragraph-$i"; val terminal = AtomicInteger(-1); val done = CountDownLatch(1)
                var submitted = 0L; val first = java.util.concurrent.atomic.AtomicLong(-1)
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String) = Unit
                    override fun onAudioAvailable(utteranceId:String,audio:ByteArray) { if(utteranceId==id && audio.any { it != 0.toByte() }) first.compareAndSet(-1,SystemClock.elapsedRealtime()-submitted) }
                    override fun onDone(utteranceId:String) { if(utteranceId==id) { terminal.set(0); done.countDown() } }
                    @Deprecated("legacy") override fun onError(utteranceId:String) { if(utteranceId==id) done.countDown() }
                })
                assertEquals(0,tts.setSpeechRate(rate))
                submitted = SystemClock.elapsedRealtime()
                assertEquals(0,tts.synthesizeToFile("The red kite flew over the garden on a sunny afternoon.",Bundle(),file,id))
                assertTrue(done.await(60,TimeUnit.SECONDS)); assertEquals(0,terminal.get()); assertTrue(first.get() >= 0)
                val elapsedMs = SystemClock.elapsedRealtime()-submitted
                val wav = file.readBytes(); val b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
                assertEquals("RIFF",String(wav,0,4,Charsets.US_ASCII)); assertEquals("data",String(wav,36,4,Charsets.US_ASCII))
                val duration = b.getInt(40).toDouble()/b.getInt(28); assertTrue(duration > 0)
                assertEquals(args.getString("qaHz")!!.toInt(),b.getInt(24))
                val measurement = "model=$model i=$i rate=$rate sr=${b.getInt(24)} audioSeconds=$duration firstPcmMs=${first.get()} completionMs=$elapsedMs rtf=${elapsedMs/(duration*1000)}"
                inst.sendStatus(0, Bundle().apply { putString("stream", "\n$measurement\n") })
            }
        } finally { tts.shutdown(); file.delete(); store.edit().putString("current_model",oldModel).putString("current_voice",oldVoice).commit() }
    }
}
