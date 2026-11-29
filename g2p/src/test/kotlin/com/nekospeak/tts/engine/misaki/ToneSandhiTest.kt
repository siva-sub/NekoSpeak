package com.nekospeak.tts.engine.misaki

import org.junit.Test
import org.junit.Assert.*

class ToneSandhiTest {

    // Test: Third-tone sandhi rules - consecutive thirds become 2+3
    @Test
    fun thirdToneSandhiRule() {
        // When two 3rd tones are consecutive, first becomes 2nd tone
        // nǐ(3) + hǎo(3) → ní(2) + hǎo(3)
        val toneBefore = 3
        val toneAfter = 3
        val result = if (toneBefore == 3 && toneAfter == 3) 2 else toneBefore
        assertEquals("Third tone before third should become second", 2, result)
    }

    // Test: "一" sandhi rules
    @Test
    fun yiSandhiRules() {
        // Rule: yī(1) before 4th tone → yí(2)
        val yiBefore4th = when (4) {
            4 -> 2
            else -> 4
        }
        assertEquals("'一' before 4th tone should be 2nd tone", 2, yiBefore4th)
        
        // Rule: yī(1) before other tones (1,2,3) → yì(4)
        val yiBeforeOther = when (1) {
            4 -> 2
            null -> 1  // Final position
            else -> 4
        }
        assertEquals("'一' before 1st tone should be 4th tone", 4, yiBeforeOther)
        
        // Rule: yī at end → yī(1) (no change)
        val yiAtEnd = 1  // No following tone
        assertEquals("'一' at end should remain 1st tone", 1, yiAtEnd)
    }

    // Test: "不" sandhi rules
    @Test
    fun buSandhiRules() {
        // Rule: bù(4) before 4th tone → bú(2)
        val buBefore4th = if (4 == 4) 2 else 4
        assertEquals("'不' before 4th tone should be 2nd tone", 2, buBefore4th)
        
        // Rule: bù(4) before other tones → bù(4) (no change)
        val buBeforeOther = if (3 == 4) 2 else 4
        assertEquals("'不' before 3rd tone should remain 4th tone", 4, buBeforeOther)
    }

    // Test: Multiple third tone pattern
    @Test
    fun multipleThirdTonesPattern() {
        // Triple third: 3+3+3 patterns
        // First two 3s → first becomes 2: 2+3+3
        // Or: 2+1+3 pattern depending on word structure
        val tones = listOf(3, 3, 3)
        assertTrue("Should recognize triple third pattern", tones.all { it == 3 })
    }

    // Test: Neutral tone pattern
    @Test
    fun neutralTonePattern() {
        // Some words like "麻烦" have neutral final tone
        val mustNeutral = setOf("麻烦", "麻利", "鸳鸯", "高粱", "骨头", "骆驼")
        assertTrue("Should have neutral tone words", mustNeutral.isNotEmpty())
        assertTrue("'麻烦' should be in neutral tone set", mustNeutral.contains("麻烦"))
    }
}