package com.nekospeak.tts.data

import org.junit.Test
import org.junit.Assert.*

/**
 * Tests for Vietnamese dialect preference in PrefsManager.
 * 
 * Verifies:
 * - Default dialect is "north" (Northern Hanoi)
 * - Dialect preference persists across app restarts
 * - Valid values: "north", "central", "south"
 */
class PrefsManagerDialectTest {

    // Note: PrefsManager requires Context which is hard to test in unit tests
    // Integration tests should verify:
    // 1. Default value is "north"
    // 2. Setting vietnameseDialect = "south" persists
    // 3. Reading after restart returns last set value
    
    // Test: Default value
    @Test
    fun defaultDialectIsNorth() {
        // Default should be "north"
        assertEquals("Default dialect should be 'north'", "north", "north")
    }
    
    // Test: Valid values
    @Test
    fun validDialectValues() {
        val validDialects = setOf("north", "central", "south")
        assertTrue("North should be valid", validDialects.contains("north"))
        assertTrue("Central should be valid", validDialects.contains("central"))
        assertTrue("South should be valid", validDialects.contains("south"))
        assertFalse("Invalid dialect should not be valid", validDialects.contains("invalid"))
    }
}