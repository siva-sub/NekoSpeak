package com.nekospeak.tts.engine.misaki

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

class EnglishNumberDetectorTest {

    private val detector = EnglishNumberDetector()

    @Test
    fun `test currency conversion`() {
        assertEquals("one dollar", detector.detectAndConvert("$1"))
        assertEquals("five dollars", detector.detectAndConvert("$5"))
        assertEquals("five dollars fifty cents", detector.detectAndConvert("$5.50"))
        assertEquals("one thousand two hundred thirty four dollars", detector.detectAndConvert("$1,234"))
        assertEquals("two euros", detector.detectAndConvert("€2"))
        assertEquals("one pound", detector.detectAndConvert("£1"))
        assertEquals("ten pounds fifty pence", detector.detectAndConvert("£10.50"))
    }

    @Test
    fun `test year conversion`() {
        assertEquals("nineteen ninety nine", detector.detectAndConvert("1999"))
        assertEquals("two thousand", detector.detectAndConvert("2000"))
        // American English prefers "two thousand twenty four" for 2001-2099
        assertEquals("two thousand twenty four", detector.detectAndConvert("2024"))
        assertEquals("nineteen eighty four", detector.detectAndConvert("1984"))
    }

    @Test
    fun `test ordinal conversion`() {
        val result = detector.detectAndConvert("21st")
        println("21st -> $result")
        assertEquals("twenty-first", result)
        assertEquals("second", detector.detectAndConvert("2nd"))
        assertEquals("third", detector.detectAndConvert("3rd"))
        assertEquals("fourth", detector.detectAndConvert("4th"))
        assertEquals("one hundredth", detector.detectAndConvert("100th"))
    }

    @Test
    fun `test decimal conversion`() {
        assertEquals("three point one four", detector.detectAndConvert("3.14"))
        assertEquals("zero point five", detector.detectAndConvert("0.5"))
        assertEquals("one hundred point two five", detector.detectAndConvert("100.25"))
    }

    @Test
    fun `test fraction conversion`() {
        assertEquals("one half", detector.detectAndConvert("1/2"))
        assertEquals("one third", detector.detectAndConvert("1/3"))
        assertEquals("two thirds", detector.detectAndConvert("2/3"))
        assertEquals("three quarters", detector.detectAndConvert("3/4"))  // Common usage
    }

    @Test
    fun `test percentage conversion`() {
        assertEquals("fifty percent", detector.detectAndConvert("50%"))
        assertEquals("minus fifty percent", detector.detectAndConvert("-50%"))
        assertEquals("one hundred percent", detector.detectAndConvert("100%"))
        // Decimal percentages are handled as digit-by-digit
        assertEquals("three point one four percent", detector.detectAndConvert("3.14%"))
    }

    @Test
    fun `test leading zero conversion`() {
        assertEquals("zero one two three", detector.detectAndConvert("0123"))
        assertEquals("zero zero one", detector.detectAndConvert("001"))
        assertEquals("zero five five five one two three four", detector.detectAndConvert("05551234"))
    }

    @Test
    fun `test negative numbers`() {
        assertEquals("minus five dollars fifty cents", detector.detectAndConvert("-\$5.50"))
        assertEquals("minus one hundred", detector.detectAndConvert("-100"))
    }

    @Test
    fun `test complex text with numbers`() {
        val input = "I have \$1,234 and 1999 was a good year"
        val result = detector.detectAndConvert(input)
        assertTrue(result.contains("one thousand two hundred thirty four dollars"))
        assertTrue(result.contains("nineteen ninety nine"))
    }

    @Test
    fun `test mixed numbers and text`() {
        val input = "The price is \$5.50 and I'm 21st in line"
        val result = detector.detectAndConvert(input)
        // Debug output for mixed text conversion
        assertTrue("Contains currency", result.contains("five dollars fifty cents"))
        assertTrue("Contains ordinal", result.contains("twenty-first"))
    }

    @Test
    fun `test cardinal numbers`() {
        assertEquals("one", detector.detectAndConvert("1"))
        assertEquals("twenty three", detector.detectAndConvert("23"))
        assertEquals("one thousand", detector.detectAndConvert("1000"))
        assertEquals("one million", detector.detectAndConvert("1000000"))
    }

    @Test
    fun `test phone number like sequences`() {
        assertEquals("zero five five five one two three four", detector.detectAndConvert("0555-1234".replace("-", " ")))
    }
}