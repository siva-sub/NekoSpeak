package com.nekospeak.tts.audio

import org.junit.Assert.*
import org.junit.Test

class PreviewRouteTest {
    @Test fun aFlushedUtteranceCannotClearItsReplacement() {
        val routes = PreviewRoute()
        val events = mutableListOf<String>()
        val client = Any()
        val a = routes.begin(client) { events.add("apply A"); return@begin { events.add("clear A") } }
        val b = routes.begin(client) { events.add("apply B"); return@begin { events.add("clear B") } }
        assertNotEquals(a, b)
        assertFalse(routes.finish(client, a))
        assertFalse(routes.finish(client, null))
        routes.dispose(Any())
        assertEquals(listOf("apply A", "clear A", "apply B"), events)
        assertTrue(routes.finish(client, b))
        assertFalse(routes.finish(client, b))
        routes.dispose(client)
        assertEquals(listOf("apply A", "clear A", "apply B", "clear B"), events)
    }
}
