package com.nekospeak.tts.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechModelIdentityTest {
    @Test fun preservesLegacyAndUnknownDistinctions() {
        mapOf(
            "kokoro_v1.0" to SpeechModelIdentity.Kokoro,
            "piper_en_US-amy-low" to SpeechModelIdentity.PiperVoice,
            "piperX" to SpeechModelIdentity.LegacyPiper,
            "OmniVoiceOld" to SpeechModelIdentity.RemovedOmniVoice,
            "" to SpeechModelIdentity.Unknown,
            "misaki" to SpeechModelIdentity.Unknown,
        ).forEach { (stored, expected) -> assertEquals(stored, expected, SpeechModelIdentity.from(stored)) }
    }
}
