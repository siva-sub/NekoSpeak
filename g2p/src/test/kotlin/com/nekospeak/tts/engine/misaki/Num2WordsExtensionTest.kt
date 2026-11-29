package com.nekospeak.tts.engine.misaki

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Quick manual test for Num2Words extension methods
 */
class Num2WordsExtensionTest {
    @Test
    fun `test convertYear 1999`() {
        val result = Num2Words.convertYear(1999)
        println("1999 -> $result")
        assertEquals("nineteen ninety nine", result)
    }

    @Test
    fun `test convertYear 2024`() {
        val result = Num2Words.convertYear(2024)
        println("2024 -> $result")
        // American English commonly uses "two thousand twenty four" for 2001-2099
        assertEquals("two thousand twenty four", result)
    }

    @Test
    fun `test convertFraction`() {
        val result = Num2Words.convertFraction(1, 2)
        println("1/2 -> $result")
        assertEquals("one half", result)
    }
}
