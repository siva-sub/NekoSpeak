package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.PrefsManager
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in only: run the stock reader against installed models in the disposable QA namespace. */
class HandsetModelReaderTest {
    @Test fun selectedModelUsesStandardVoiceApi() {
        val inst=InstrumentationRegistry.getInstrumentation(); val args=InstrumentationRegistry.getArguments()
        val model=args.getString("qaModel"); val voice=args.getString("qaVoice")
        assumeTrue(inst.targetContext.packageName.endsWith(".handsetqa") && model != null && voice != null)
        val prefs=PrefsManager.forApp(inst.targetContext)
        val oldModel=prefs.currentModel; val oldVoice=prefs.currentVoice
        try {
            prefs.currentModel=model!!; prefs.currentVoice=voice!!
            SystemReadAloudTest().stockReaderSetsLanguageSelectsVoiceAndReadsQueue()
            org.junit.Assert.assertEquals(voice,prefs.currentVoice)
        } finally { prefs.currentModel=oldModel; prefs.currentVoice=oldVoice }
    }
}
