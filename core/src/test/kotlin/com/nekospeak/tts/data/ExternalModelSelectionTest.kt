package com.nekospeak.tts.data

import org.junit.Assert.*
import org.junit.Test

class ExternalModelSelectionTest {
    @Test fun onlyPublicConcreteModelsCanBeExplicitlyRequested() {
        listOf("pocket_v1", "kitten2_nano_en", "kitten2_mini_en", SpeechModelIdentity.PARADEE_ENGLISH_ID, "supertonic", "kokoro_v1.0", EngineSelection.BUNDLED_PIPER)
            .forEach { assertTrue(it, EngineSelection.permitsExternalId(it)) }
        listOf("misaki", "piper", "piper_", "piper_../escape", "piper_" + "a".repeat(129),
            "omnivoice", "unknown", "moss_nano", "kitten_nano")
            .forEach { assertFalse(it, EngineSelection.permitsExternalId(it)) }
    }
}
