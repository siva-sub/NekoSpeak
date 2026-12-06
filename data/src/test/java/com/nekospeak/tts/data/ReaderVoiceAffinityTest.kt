package com.nekospeak.tts.data

import org.junit.Assert.*
import org.junit.Test

class ReaderVoiceAffinityTest {
    @Test
    fun sameReverbReferenceAcrossLanguagesButNotDifferentEnrollments() {
        val a = "c" + "a".repeat(32)
        val b = "c" + "b".repeat(32)
        val anchor = ReaderVoiceChoice("reverb_q8", "reverb:en_$a")
        val spanish = ReaderBank("reverb_q8", listOf("reverb:es_$b", "reverb:es_$a"))
        assertEquals("reverb:es_$a", ReaderVoiceAffinity.ranked(anchor, spanish).voices.first())
        assertFalse(
            ReaderVoiceAffinity.same(anchor, ReaderVoiceChoice("reverb_q8", "reverb:es_$b")),
        )
    }

    @Test
    fun multilingualSpeakerWinsNotJustGender() {
        val anchor = ReaderVoiceChoice("supertonic", "supertonic_F3@ar")
        val bank =
            ReaderBank("supertonic", listOf("supertonic_M1", "supertonic_F1", "supertonic_F3"))
        assertEquals("supertonic_F3", ReaderVoiceAffinity.ranked(anchor, bank).voices.first())
        assertFalse(
            ReaderVoiceAffinity.same(anchor, ReaderVoiceChoice("supertonic", "supertonic_F1")),
        )
    }

    @Test
    fun unknownOrSimilarIsNeverCalledSameSpeaker() {
        assertFalse(
            ReaderVoiceAffinity.same(
                ReaderVoiceChoice("supertonic", "supertonic_F3"),
                ReaderVoiceChoice("mithi_tiny", "mithi:ta:charvi"),
            ),
        )
        assertTrue(
            ReaderVoiceAffinity.same(
                ReaderVoiceChoice("mithi_tiny", "mithi:ta:charvi"),
                ReaderVoiceChoice("mithi_tiny", "mithi:en:charvi"),
            ),
        )
    }
}
