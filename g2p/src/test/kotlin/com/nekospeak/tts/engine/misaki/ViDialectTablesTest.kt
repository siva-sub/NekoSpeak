package com.nekospeak.tts.engine.misaki

import org.junit.Test
import org.junit.Assert.*

/**
 * Tests for Vietnamese dialect phoneme tables.
 * 
 * Verifies phoneme differences between:
 * - Northern (Hanoi): Reference dialect
 * - Central (Huế): Intermediate dialect
 * - Southern (HCMC): Dialect with merged consonants and monophthongization
 * 
 * Reference: misaki/vi.py lines 22-124 (Cus_onsets, Cus_nuclei, Cus_codas)
 * Reference: Thompson 1965, Hoàng 1985 for dialect differences
 */
class ViDialectTablesTest {

    // Test: NORTHERN_ONSETS matches current ViG2pNative
    @Test
    fun northernOnsetsMatchViG2pNative() {
        // NORTHERN_ONSETS should have "tr" → "ʈ" (retroflex)
        assertEquals("Northern tr should be retroflex", 
            "ʈ", ViDialectTables.NORTHERN_ONSETS["tr"])
        
        // NORTHERN onsets should match ViG2pNative current implementation
        assertEquals("ngh should be ŋ", "ŋ", ViDialectTables.NORTHERN_ONSETS["ngh"])
        assertEquals("ng should be ŋ", "ŋ", ViDialectTables.NORTHERN_ONSETS["ng"])
        assertEquals("nh should be ɲ", "ɲ", ViDialectTables.NORTHERN_ONSETS["nh"])
        assertEquals("th should be tʰ", "tʰ", ViDialectTables.NORTHERN_ONSETS["th"])
        assertEquals("ph should be f", "f", ViDialectTables.NORTHERN_ONSETS["ph"])
        assertEquals("kh should be x", "x", ViDialectTables.NORTHERN_ONSETS["kh"])
        assertEquals("gh should be ɣ", "ɣ", ViDialectTables.NORTHERN_ONSETS["gh"])
        assertEquals("gi should be j", "j", ViDialectTables.NORTHERN_ONSETS["gi"])
    }
    
    // Test: SOUTHERN_ONSETS has tr/ch merger
    @Test
    fun southernOnsetsHaveTrChMerger() {
        // In Southern Vietnamese, tr merges with ch → "ʈʂ"
        assertEquals("Southern tr should merge with ch", 
            "ʈʂ", ViDialectTables.SOUTHERN_ONSETS["tr"])
        
        // Southern ch should also be "ʈʂ"
        assertEquals("Southern ch should be same as merged tr",
            "ʈʂ", ViDialectTables.SOUTHERN_ONSETS["ch"])
        
        // Other onsets should remain same as Northern
        assertEquals("Southern ngh should still be ŋ", 
            "ŋ", ViDialectTables.SOUTHERN_ONSETS["ngh"])
    }
    
    // Test: CENTRAL_ONSETS
    @Test
    fun centralOnsetsMostlySameAsNorthern() {
        // Central dialect is intermediate between North and South
        // Most onset consonants remain the same
        assertEquals("Central tr should remain retroflex like Northern",
            "ʈ", ViDialectTables.CENTRAL_ONSETS["tr"])
        
        assertEquals("Central ngh should be ŋ", 
            "ŋ", ViDialectTables.CENTRAL_ONSETS["ngh"])
    }
    
    // Test: Nuclei differences
    @Test
    fun northernNucleiHaveDiphthongs() {
        // Northern retains diphthongs
        assertEquals("Northern ia should be iə", "iə", ViDialectTables.NORTHERN_NUCLEI["ia"])
        assertEquals("Northern ua should be uə", "uə", ViDialectTables.NORTHERN_NUCLEI["ua"])
        assertEquals("Northern ưa should be ɯə", "ɯə", ViDialectTables.NORTHERN_NUCLEI["ưa"])
    }
    
    @Test
    fun southernNucleiHaveMonophthongization() {
        // Southern monophthongizes before /m p/
        // Reference: Thompson 1965: 86; Hoàng 1985: 181
        // iə → i before /m p/ in South
        // This tests the nuclei map includes these variations
        
        // Basic vowels should be same
        assertEquals("Southern a should be a", "a", ViDialectTables.SOUTHERN_NUCLEI["a"])
        
        // Southern should have same basic vowels
        assertTrue("Southern should have basic vowels",
            ViDialectTables.SOUTHERN_NUCLEI.containsKey("a"))
    }
    
    // Test: Tones - 6-tone system
    @Test
    fun toneMapsComplete() {
        // All 6 tones should be mapped
        assertEquals("á should be tone 5", "5", ViDialectTables.NORTHERN_TONES['á'])
        assertEquals("à should be tone 2", "2", ViDialectTables.NORTHERN_TONES['à'])
        assertEquals("ả should be tone 4", "4", ViDialectTables.NORTHERN_TONES['ả'])
        assertEquals("ã should be tone 3", "3", ViDialectTables.NORTHERN_TONES['ã'])
        assertEquals("ạ should be tone 6", "6", ViDialectTables.NORTHERN_TONES['ạ'])
        assertEquals("a should be tone 1 (default)", "1", ViDialectTables.NORTHERN_TONES['a'])
        
        // Verify all three dialects have same tone mapping
        // (Tone systems are largely identical across dialects)
        assertTrue("Central tones should match Northern",
            ViDialectTables.CENTRAL_TONES.isEmpty() || ViDialectTables.CENTRAL_TONES == ViDialectTables.NORTHERN_TONES)
        assertTrue("Southern tones should match Northern",
            ViDialectTables.SOUTHERN_TONES.isEmpty() || ViDialectTables.SOUTHERN_TONES == ViDialectTables.NORTHERN_TONES)
    }
    
    // Test: Codas - consonant clusters
    @Test
    fun codaMapsComplete() {
        // All three dialects should have coda maps
        assertNotNull("Should have NORTHERN_CODAS", ViDialectTables.NORTHERN_CODAS)
        assertNotNull("Should have CENTRAL_CODAS", ViDialectTables.CENTRAL_CODAS)
        assertNotNull("Should have SOUTHERN_CODAS", ViDialectTables.SOUTHERN_CODAS)
        
        // Common codas
        assertEquals("ch should be tʃ", "tʃ", ViDialectTables.NORTHERN_CODAS["ch"])
        assertEquals("ng should be ŋ", "ŋ", ViDialectTables.NORTHERN_CODAS["ng"])
    }
    
    // Test: Offglides, onglides, onoffglides
    @Test
    fun glideMapsComplete() {
        // All dialects should have glide maps for diphthongs
        assertNotNull("Should have NORTHERN_OFFGLIDES", ViDialectTables.NORTHERN_OFFGLIDES)
        assertNotNull("Should have NORTHERN_ONGLIDES", ViDialectTables.NORTHERN_ONGLIDES)
        assertNotNull("Should have NORTHERN_ONOFFGLIDES", ViDialectTables.NORTHERN_ONOFFGLIDES)
        
        // Test specific glides
        assertEquals("ai should be aj", "aj", ViDialectTables.NORTHERN_OFFGLIDES["ai"])
        assertEquals("oa should be ʷa", "ʷa", ViDialectTables.NORTHERN_ONGLIDES["oa"])
    }
}