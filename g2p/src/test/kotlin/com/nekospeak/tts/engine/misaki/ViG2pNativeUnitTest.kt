package com.nekospeak.tts.engine.misaki

import org.junit.Assert.assertEquals
import org.junit.Test

class ViG2pNativeUnitTest {
    @Test
    fun testConvertsCoreSyllables() {
        val g2p = ViG2pNative()
        assertEquals("sin1", g2p.toIpa("xin"))
        assertEquals("caw2", g2p.toIpa("chào"))
        assertEquals("viət6", g2p.toIpa("việt"))
        assertEquals("ŋɯəj2", g2p.toIpa("người"))
    }

    @Test
    fun testForeignWordFallbackPath() {
        val g2p = ViG2pNative { token ->
            if (token == "python") "paɪθɑn" else null
        }
        assertEquals("paɪθɑn", g2p.toIpa("python"))
    }
}
