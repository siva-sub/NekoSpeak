package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.*
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class MithiLanguageTest {
    @Test
    fun namedLanguageBankAndVoiceProducesReaderAudio() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val args = InstrumentationRegistry.getArguments()
        val model = args.getString("mithiModel")
        val lang = args.getString("mithiLanguage")
        assumeTrue(
            ctx.packageName.endsWith(".handsetqa") &&
                model in setOf("mithi_tiny", "mithi_edge", "mithi_flash") &&
                lang != null,
        )
        val prefs = PrefsManager.forApp(ctx)
        val before = prefs.currentModel to prefs.currentVoice
        val voice = "mithi:$lang:charvi"
        try {
            prefs.selectModel(requireNotNull(model), voice)
            assertEquals(voice, prefs.currentVoice)
            val text =
                if (lang == "en") "Please bring the red flowers inside."
                else
                    IndicSamples.byLanguage
                        .getValue(requireNotNull(lang))
                        .substringBefore("।")
                        .substringBefore(".")
            assertEquals(
                24000,
                readerWaveSampleRate(
                    ctx.packageName,
                    null,
                    text,
                    120,
                    saveWave = File(ctx.cacheDir, "$model-$lang.wav"),
                    frameworkVoice = voice,
                    expectedLanguage = "$lang-IN",
                ),
            )
        } finally {
            prefs.selectModel(before.first, before.second)
        }
    }
}
