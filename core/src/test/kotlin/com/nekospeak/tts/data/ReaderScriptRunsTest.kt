package com.nekospeak.tts.data

import org.junit.Assert.*
import org.junit.Test

class ReaderScriptRunsTest {
    private fun runs(s: String) = ReaderScriptRuns.split(s).map { s.substring(it.start, it.end) }

    @Test
    fun bilingualHeading() {
        assertEquals(
            listOf("Upcoming Events ", "(நாட்காட்டி)"),
            runs("Upcoming Events (நாட்காட்டி)"),
        )
    }

    @Test
    fun noSpacesAndRepeatedSwitches() {
        assertEquals(listOf("நாள்2026", "Events ", "நாளை"), runs("நாள்2026Events நாளை"))
    }

    @Test
    fun japaneseKeepsHanAndKanaTogether() {
        assertEquals(1, runs("明日のカレンダーです。").size)
    }
}
