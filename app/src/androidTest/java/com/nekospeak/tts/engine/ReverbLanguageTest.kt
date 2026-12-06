package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.*
import java.io.File
import org.junit.*
import org.junit.Assert.*

class ReverbLanguageTest {
    @Test
    fun namedRomancePresetReadsText() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val lang = InstrumentationRegistry.getArguments().getString("reverbLanguage")
        Assume.assumeTrue(ctx.packageName.endsWith(".handsetqa") && lang in listOf("es", "fr"))
        val fr = lang == "fr"
        val id = if (fr) "reverb:fr_female_standard" else "reverb:es_male_standard_1"
        val prefs = PrefsManager.forApp(ctx)
        val before = prefs.currentModel to prefs.currentVoice
        try {
            prefs.selectModel("reverb_q8", id)
            assertEquals(
                24000,
                readerWaveSampleRate(
                    ctx.packageName,
                    null,
                    if (fr) "Les enfants vont à la maison."
                    else "Las flores rojas están en el jardín.",
                    120,
                    saveWave = File(ctx.cacheDir, "reverb-$lang.wav"),
                    frameworkVoice = id,
                    expectedLanguage = if (fr) "fr-FR" else "es-ES",
                ),
            )
        } finally {
            prefs.selectModel(before.first, before.second)
        }
    }
}
