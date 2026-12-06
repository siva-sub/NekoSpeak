package com.nekospeak.tts.data

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class Supertonic3CatalogTest {
    @Test
    fun staleSameSizeCannotImpersonateV3() {
        val file = File.createTempFile("supertonic-v3-test", ".bin")
        try {
            file.writeText("abc")
            val good =
                Supertonic3Catalog.Part(
                    "graph",
                    "url",
                    3,
                    "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                )
            assertTrue(Supertonic3Catalog.valid(good, file))
            assertFalse(Supertonic3Catalog.valid(good.copy(sha = "0".repeat(64)), file))
            assertEquals(16, Supertonic3Catalog.parts.size)
            assertEquals(10, Supertonic3Catalog.parts.count { it.path.contains("/voice_styles/") })
        } finally {
            file.delete()
        }
    }
}
