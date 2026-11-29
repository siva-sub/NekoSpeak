package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.nekospeak.tts.data.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class PhonePhononEnrollmentTest {
    @Test
    fun missingPreviewIsNotSpokenByAnotherVoice() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(c.packageName.endsWith(".handsetqa") && InstrumentationRegistry.getArguments().getString("phoneEnrollment") == "yes")
        for ((bank, voice) in listOf(PhononImport.ID to "phonon:en:missing", PhononLibrary.MULTI to "phmulti:en:missing")) {
            assumeTrue(ModelRepository.isInstalled(c, bank) && PhononTerms.allowed(c, bank))
            readerWaveSampleRate(c.packageName, bank, voice = voice, expectedError = android.speech.tts.TextToSpeech.ERROR_INVALID_REQUEST)
        }
    }
}
