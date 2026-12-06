package com.nekospeak.tts.data

import org.junit.Assert.*
import org.junit.Test

class ReaderClauseRunsTest {
    @Test
    fun originalOffsetsSurviveScriptAndPunctuationSwitches() {
        val text = "👋 مرحبًا. Welcome to the library. Bienvenidos a la biblioteca."
        val spans =
            ReaderScriptRuns.split(text).flatMap { run ->
                ReaderClauseRuns.refine(text, run) { s ->
                    (if (s.contains("biblioteca") || s.contains("Bienvenidos")) "es" else "en") to
                        .99f
                }
            }
        assertEquals(3, spans.size)
        assertEquals(text, spans.joinToString("") { text.substring(it.start, it.end) })
        assertTrue(text.substring(spans.last().start).startsWith("Bienvenidos"))
    }

    @Test
    fun lowEvidenceDoesNotSplitShortNames() {
        val text = "Go a casa"
        assertEquals(
            listOf(ReaderRun(0, text.length)),
            ReaderClauseRuns.refine(text, ReaderRun(0, text.length)) { "en" to .3f },
        )
    }
}
