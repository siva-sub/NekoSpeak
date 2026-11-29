package com.nekospeak.tts.engine

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class OnnxRuntimeManagerTest {

    @Before
    fun setup() {
        OnnxRuntimeManager.releaseAll()
    }

    @Test
    fun sessionCacheStartsEmpty() {
        assertEquals(0, OnnxRuntimeManager.cachedSessionCount())
    }

    @Test
    fun isSessionCachedReturnsFalseForUnknownKey() {
        assertFalse(OnnxRuntimeManager.isSessionCached("nonexistent"))
    }

    @Test
    fun getSessionReturnsNullForUnknownKey() {
        assertNull(OnnxRuntimeManager.getSession("nonexistent"))
    }

    @Test
    fun releaseSessionIsNoopForUnknownKey() {
        OnnxRuntimeManager.releaseSession("nonexistent")
        assertEquals(0, OnnxRuntimeManager.cachedSessionCount())
    }

    @Test
    fun releaseAllClearsCache() {
        OnnxRuntimeManager.releaseAll()
        assertEquals(0, OnnxRuntimeManager.cachedSessionCount())
    }
}
