package com.nekospeak.tts.engine.misaki

import org.junit.Assert.assertEquals
import org.junit.Test

class Num2WordsUnitTest {
    @Test
    fun testOrdinalConversion() {
        assertEquals("first", Num2Words.toOrdinalWords(1))
        assertEquals("second", Num2Words.toOrdinalWords(2))
        assertEquals("twentieth", Num2Words.toOrdinalWords(20))
    }
}
