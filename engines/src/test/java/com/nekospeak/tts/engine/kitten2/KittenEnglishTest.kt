package com.nekospeak.tts.engine.kitten2

import org.junit.Assert.*
import org.junit.Test

class KittenEnglishTest {
    @Test fun eachCheckpointUsesItsTrainingFold() {
        assertEquals("l l ø ɛ g", KittenEnglish.fold("ɫ ɭ ɵ ε g",false))
        assertEquals("ɡ a",KittenEnglish.fold("g\ta#",true))
    }
    @Test fun shortTextIsPhonemizedOnceAndLongTextSplitsWithoutLosingWords() {
        var calls=0; assertEquals(listOf("hello"),KittenEnglish.chunks("hello") { calls++; it }); assertEquals(1,calls)
        val text = "word ".repeat(200).trimEnd()
        val chunks = KittenEnglish.chunks(text) { it }; assertTrue(chunks.all { it.length <= 350 }); assertEquals(text,chunks.joinToString(" "))
    }
    @Test fun readerSymbolsAreSpoken() {
        val v=KittenEnglish.normalize("See www.example.com at 4:05pm; 2 × 3 = 6.")
        assertTrue(v.contains("link")); assertTrue(v.contains("4 oh 5 P M")); assertTrue(v.contains("times")); assertTrue(v.contains("equals"))
    }
}
