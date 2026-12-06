package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.*
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Real stock language+voice selection, separate WAVs for blind native-script transcription. */
class MultilingualReaderTest {
    @Test
    fun speaksInstalledLanguageInItsOwnScript() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val lang = InstrumentationRegistry.getArguments().getString("indicLanguage")
        assumeTrue(ctx.packageName.endsWith(".handsetqa") && lang != null)
        val id = "indic_tiny_$lang"
        val sentences =
            mapOf(
                    "hi" to listOf("आज सुबह बच्चे स्कूल गए।", "बगीचे में लाल फूल खिले हैं।"),
                    "ta" to
                        listOf(
                            "இன்று காலை குழந்தைகள் பள்ளிக்குச் சென்றார்கள்.",
                            "தோட்டத்தில் சிவப்பு மலர்கள் உள்ளன.",
                        ),
                    "bn" to listOf("আজ সকালে আমরা বাজারে গেলাম।", "বাগানে লাল ফুল ফুটেছে।"),
                    "te" to
                        listOf("ఈ రోజు పిల్లలు పాఠశాలకు వెళ్లారు.", "తోటలో ఎర్రని పూలు ఉన్నాయి."),
                    "ml" to
                        listOf(
                            "ഇന്ന് രാവിലെ കുട്ടികൾ സ്കൂളിൽ പോയി.",
                            "തോട്ടത്തിൽ ചുവന്ന പൂക്കൾ ഉണ്ട്.",
                        ),
                    "gu" to listOf("આજે સવારે બાળકો શાળાએ ગયા.", "બગીચામાં લાલ ફૂલો છે."),
                    "pa" to listOf("ਅੱਜ ਸਵੇਰੇ ਬੱਚੇ ਸਕੂਲ ਗਏ।", "ਬਾਗ ਵਿੱਚ ਲਾਲ ਫੁੱਲ ਹਨ।"),
                    "kn" to
                        listOf("ಇಂದು ಬೆಳಿಗ್ಗೆ ಮಕ್ಕಳು ಶಾಲೆಗೆ ಹೋದರು.", "ತೋಟದಲ್ಲಿ ಕೆಂಪು ಹೂವುಗಳಿವೆ."),
                    "mr" to listOf("आज सकाळी मुले शाळेत गेली.", "बागेत लाल फुले आहेत."),
                    "as" to
                        listOf(
                            "আজি ৰাতিপুৱা লৰা ছোৱালীবোৰ বিদ্যালয়লৈ গল।",
                            "বাৰীত ৰঙা ফুল ফুলিছে।",
                        ),
                    "or" to listOf("ଆଜି ସକାଳେ ପିଲାମାନେ ବିଦ୍ୟାଳୟକୁ ଗଲେ।", "ବଗିଚାରେ ଲାଲ ଫୁଲ ଅଛି।"),
                    "en" to
                        listOf(
                            "Please bring the red flowers inside.",
                            "The children walked to school today.",
                        ),
                )
                .getValue(requireNotNull(lang))
        val prefs = PrefsManager.forApp(ctx)
        val old = prefs.currentModel to prefs.currentVoice
        try {
            assertTrue("Installed $id", ModelRepository.isInstalled(ctx, id))
            for ((idx, text) in sentences.withIndex()) {
                val voice = "indic:$lang:" + if (idx == 0) "female" else "male"
                prefs.selectModel(id, voice)
                assertEquals(voice, prefs.currentVoice)
                val file = File(ctx.cacheDir, "indic-$lang-$idx.wav")
                assertEquals(
                    24000,
                    readerWaveSampleRate(
                        ctx.packageName,
                        null,
                        text,
                        90,
                        saveWave = file,
                        frameworkVoice = voice,
                        expectedLanguage = "$lang-IN",
                    ),
                )
            }
        } finally {
            prefs.selectModel(old.first, old.second)
        }
    }
}
