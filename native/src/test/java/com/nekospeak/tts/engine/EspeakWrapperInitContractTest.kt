package com.nekospeak.tts.engine

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pins the initialization result classification without native code.
 *
 * The bundled eSpeak returns sample rate **0** when its data is missing (with
 * `espeakINITIALIZE_DONT_EXIT`). The old `res >= 0` check logged that as
 * "initialized successfully" and left readiness true. This contract is
 * process-order dependent to prove on device, so the classification itself is
 * pinned here deterministically.
 */
class EspeakWrapperInitContractTest {
    @Test
    fun zeroSampleRateIsFailureNotSuccess() {
        assertEquals(-1, EspeakWrapper.classifyInitResult(0))
    }

    @Test
    fun negativeResultIsFailure() {
        assertEquals(-1, EspeakWrapper.classifyInitResult(-1))
        assertEquals(-1, EspeakWrapper.classifyInitResult(Int.MIN_VALUE))
    }

    @Test
    fun positiveSampleRateIsPreserved() {
        assertEquals(22050, EspeakWrapper.classifyInitResult(22050))
    }
}
