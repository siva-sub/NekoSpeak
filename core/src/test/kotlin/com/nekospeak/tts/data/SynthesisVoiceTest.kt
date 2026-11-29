package com.nekospeak.tts.data

import org.junit.Assert.*
import org.junit.Test

class SynthesisVoiceTest {
    @Test
    fun registeredLocalCloneWinsOverMainSpeaker() {
        assertEquals(
            "cloned_fixture",
            synthesisVoice("pocket_v1", "cloned_fixture", listOf("alba"), "alba") {
                it == "cloned_fixture"
            },
        )
        assertEquals("en", ReaderVoices.voiceIdToLocale("cloned_fixture").language)
        assertEquals("en-us", ReaderVoices.voiceIdToLanguageTag("cloned_fixture"))
    }

    @Test
    fun availableRequestOverridesSavedEvenForPocket() =
        assertEquals("alba", synthesisVoice("pocket_v1", "alba", listOf("alba"), "cloned_custom"))

    @Test
    fun pocketCanResolveOfflineCloneNotListedYet() =
        assertEquals(
            "cloned_custom",
            synthesisVoice("pocket_v1", "unknown", emptyList(), "cloned_custom"),
        )

    @Test
    fun normalEngineResolvesSavedThenFirstThenNull() {
        assertEquals("b", synthesisVoice("kitten_nano", null, listOf("a", "b"), "b"))
        assertEquals("a", synthesisVoice("kitten_nano", "unknown", listOf("a", "b"), "missing"))
        assertNull(synthesisVoice("kitten_nano", null, emptyList(), "missing"))
    }
}
