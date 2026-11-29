package com.nekospeak.tts.data

import org.junit.Assert.*
import org.junit.Test

class BlindReaderPolicyTest {
    @Test
    fun newInstalledBankWorksWithoutReaderRegistration() {
        val banks =
            sequenceOf(
                ReaderBank("english-only", listOf("en")),
                ReaderBank("future-engine", listOf("ta")),
            )
        assertEquals(
            ReaderVoiceChoice("future-engine", "ta"),
            BlindReaderPolicy.choices("ta", null, "en", "en", banks) { it }.first(),
        )
    }

    @Test
    fun removedOrWrongLanguagePinCannotWin() {
        val pin = ReaderVoiceChoice("missing", "x")
        val banks =
            sequenceOf(
                ReaderBank("missing", emptyList()),
                ReaderBank("new", listOf("ta-a", "ta-b")),
            )
        assertEquals(
            "ta-b",
            BlindReaderPolicy.choices("ta", pin, "en", "ta-b", banks) { it.substringBefore('-') }
                .first()
                .voice,
        )
    }

    @Test
    fun availablePinnedVoiceWinsWithinPreferredBank() {
        val pin = ReaderVoiceChoice("bank", "ta-b")
        assertEquals(
            pin,
            BlindReaderPolicy.choices(
                    "ta",
                    pin,
                    "ta-a",
                    "ta-a",
                    sequenceOf(ReaderBank("bank", listOf("ta-a", "ta-b"))),
                ) {
                    it.substringBefore('-')
                }
                .first(),
        )
    }
}
