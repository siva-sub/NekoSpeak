package com.nekospeak.tts.engine.misaki

// The generated dictionaries request Java Unicode character classes. Android ICU already
// uses Unicode classes, but rejects the Java-only U flag. Preserve other flags (i, x).
private val supportsUnicodeFlag = runCatching { Regex("(?U)a") }.isSuccess

internal fun unicodeRegex(pattern: String): Regex {
    if (supportsUnicodeFlag || !pattern.startsWith("(?U")) return Regex(pattern)
    val compatible = if (pattern.startsWith("(?U)")) pattern.substring(4) else "(?" + pattern.substring(3)
    return Regex(compatible)
}
