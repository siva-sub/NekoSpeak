package com.nekospeak.tts.engine.phonon

import java.nio.*
import org.junit.Assert.*
import org.junit.Test

class PhononLongRecordingTest {
    private fun wav(seconds: Int, silentFirst: Int): ByteArray {
        val sr = 8000
        val n = seconds * sr
        val b = ByteBuffer.allocate(44 + 2 * n).order(ByteOrder.LITTLE_ENDIAN)
        fun tag(s: String) {
            b.put(s.toByteArray())
        }
        tag("RIFF")
        b.putInt(36 + 2 * n)
        tag("WAVE")
        tag("fmt ")
        b.putInt(16)
        b.putShort(1)
        b.putShort(1)
        b.putInt(sr)
        b.putInt(2 * sr)
        b.putShort(2)
        b.putShort(16)
        tag("data")
        b.putInt(n * 2)
        repeat(n) { i ->
            b.putShort((if (i < silentFirst * sr) 0 else if (i % 16 < 8) 5000 else -5000).toShort())
        }
        return b.array()
    }

    @Test
    fun thirtySecondsKeepsTheEndAndSkipsOnlyTheSilentOpening() {
        val pcm = PhononEnrollment.preparePcm(wav(30, 4).inputStream())
        assertEquals(720000, pcm.size)
        val lengths = mutableListOf<Int>()
        PhononEnrollment.forEachSpeechWindow(pcm) { w, n ->
            assertEquals(96000, w.size)
            lengths += n
        }
        assertEquals(List(6) { 96000 } + 48000, lengths)
    }

    @Test
    fun twoMinutesRetainsSpeechAfterTheOldLimit() {
        val pcm = PhononEnrollment.preparePcm(wav(120, 100).inputStream())
        assertEquals(120 * 24000, pcm.size)
        val lengths = mutableListOf<Int>()
        PhononEnrollment.forEachSpeechWindow(pcm) { _, n -> lengths += n }
        assertEquals(List(5) { 96000 }, lengths)
    }

    @Test
    fun overTwoMinutesIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            PhononEnrollment.preparePcm(wav(121, 0).inputStream())
        }
    }

    @Test
    fun silentInputsDoNotCreateVoices() {
        assertThrows(IllegalArgumentException::class.java) {
            PhononEnrollment.preparePcm(wav(30, 30).inputStream())
        }
    }
}
