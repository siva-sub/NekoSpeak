package com.nekospeak.tts.engine.misaki

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ViG2pNativeInstrumentedTest {
    private lateinit var viG2p: ViG2pNative

    @Before
    fun setup() {
        viG2p = ViG2pNative()
    }

    @Test
    fun testBasicVietnameseWords() {
        val fixtures = listOf(
            "xin" to "sin1",
            "chào" to "caw2",
            "việt" to "viət6",
            "người" to "ŋɯəj2"
        )
        for ((input, expected) in fixtures) {
            assertEquals("VI fixture '$input'", expected, viG2p.toIpa(input))
        }
    }
}
