package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Output intentionally retained only with the explicit QA argument. Use independent blind transcription. */
class KittenSpeechQualityTest {
    @Test fun exportRealReaderPcm() {
        val inst = InstrumentationRegistry.getInstrumentation(); val args = InstrumentationRegistry.getArguments()
        val ctx = inst.targetContext; val model = args.getString("qaModel"); val voice = args.getString("qaVoice")
        assumeTrue(ctx.packageName.endsWith(".handsetqa") && model != null && voice != null)
        val reader = args.getString("readerEngine") ?: ctx.packageName
        require(reader == ctx.packageName || reader == "com.nekospeak.tts")
        val folder = File(ctx.cacheDir,"quality").apply { mkdirs() }
        val sentences = listOf("The blue train stops at the station.", "Please bring three red apples to the kitchen.", "I left my keys on the table by the window.")
        val prefs = ctx.getSharedPreferences("nekospeak_prefs",0)
        val beforeModel = prefs.getString("current_model",null); val beforeVoice = prefs.getString("current_voice",null)
        try {
            check(prefs.edit().putString("current_model",model).putString("current_voice",voice).commit())
            for ((idx,text) in sentences.withIndex()) {
                val dest = File(folder,"sample-$idx.wav")
                assertEquals(24000,readerWaveSampleRate(reader,null,text,100,saveWave=dest))
            }
        } finally { prefs.edit().putString("current_model",beforeModel).putString("current_voice",beforeVoice).commit() }
    }
}
