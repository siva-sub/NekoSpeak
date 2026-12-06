package com.nekospeak.tts.engine

import java.lang.Character.UnicodeScript

/**
 * LanguageDetector: Utility class for Unicode script detection and language routing.
 * 
 * Handles Hanzi disambiguation via kana heuristic and provides text segmentation
 * by script for mixed-language text processing.
 */
class LanguageDetector {
    
    companion object {
        // Unicode script to language mapping for non-Han scripts
        private val SCRIPT_MAP = mapOf(
            UnicodeScript.HIRAGANA to "ja",
            UnicodeScript.KATAKANA to "ja",
            UnicodeScript.HANGUL to "ko",
            UnicodeScript.HEBREW to "he",
            UnicodeScript.LATIN to "en" // Default for Latin script
        )
        
        // Hanzi Unicode range
        private const val HAN_START = 0x4E00
        private const val HAN_END = 0x9FFF
        
        // Regex for text segmentation by script
        // Matches: Hanzi, Hiragana/Katakana, Hangul, Hebrew, Latin words, Other
        private val SCRIPT_SEQUENCE = Regex(
            "([\\p{IsHan}]+|[\\p{IsHiragana}\\p{IsKatakana}ー]+|[\\p{IsHangul}]+|[\\p{IsHebrew}]+|[A-Za-z0-9][A-Za-z0-9'._-]*|[^A-Za-z0-9\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}\\p{IsHebrew}]+)"
        )
    }
    
    /**
     * Detects the Unicode script of the first non-whitespace character in text.
     * 
     * @param text Input text
     * @return Unicode script of first non-whitespace character, or null if text is empty/whitespace-only
     */
    fun detectScript(text: String): UnicodeScript? {
        // Find first non-whitespace character
        val firstChar = text.trim().firstOrNull() ?: return null
        
        // Use ICU Unicode script detection
        return UnicodeScript.of(firstChar.code)
    }
    
    /**
     * Detects language for text using script detection and Hanzi disambiguation heuristic.
     * 
     * Hanzi disambiguation rule: If hiragana/katakana present in text, treat Hanzi as Japanese.
     * Otherwise, use fallback language (defaults to Chinese).
     * 
     * @param text Input text
     * @param fallbackLanguage Fallback language for ambiguous cases (default: "zh" for Hanzi-only)
     * @return Language code (e.g., "ja", "zh", "ko", "he", "en") or null if unknown
     */
    fun detectLanguage(text: String, fallbackLanguage: String? = null): String? {
        if (text.isBlank()) return fallbackLanguage
        
        val script = detectScript(text) ?: return fallbackLanguage
        
        // Handle Han (Hanzi) script specially
        if (script == UnicodeScript.HAN) {
            // Check for kana presence - if present, treat as Japanese
            val hasKana = text.any { char ->
                val charScript = UnicodeScript.of(char.code)
                charScript == UnicodeScript.HIRAGANA || charScript == UnicodeScript.KATAKANA
            }
            
            return if (hasKana) "ja" else (fallbackLanguage ?: "zh")
        }
        
        // For other scripts, use SCRIPT_MAP
        return SCRIPT_MAP[script] ?: fallbackLanguage
    }
    
    /**
     * Segments text by script/language for mixed-language text processing.
     * 
     * @param text Input text (potentially mixed-language)
     * @param fallbackLanguage Language to use for genuinely ambiguous runs. Han is the
     *   ambiguous case: a Han run contains no kana, so it cannot be told apart from Chinese
     *   hanzi by charset alone. The caller's requested language is the only reliable signal,
     *   so it must be passed here - otherwise every Han run is classified "zh" and Japanese
     *   kanji gets read with pinyin readings.
     * @return List of (language_code, segment_text) pairs
     */
    fun segmentByLanguage(
        text: String,
        fallbackLanguage: String? = null,
    ): List<Pair<String, String>> {
        if (text.isBlank()) return emptyList()

        val segments = mutableListOf<Pair<String, String>>()

        SCRIPT_SEQUENCE.findAll(text).forEach { match ->
            val segmentText = match.value

            // Detect language for this segment
            val language = detectLanguage(segmentText, fallbackLanguage) ?: "unknown"

            segments.add(Pair(language, segmentText))
        }

        return segments
    }
}