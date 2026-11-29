package com.nekospeak.tts.engine.misaki

/**
 * Detects and converts various number formats in English text to their verbal form.
 * Handles years, currency, ordinals, decimals, fractions, percentages, and leading zeros.
 * 
 * Reference: misaki/en.py lines 372-398
 */
class EnglishNumberDetector {
    
    // Year: 1900-2999 (spoken as "nineteen ninety nine" not "one thousand...")
    private val YEAR_REGEX = Regex("""\b((?:19|20)\d{2})\b""")
    
    // Currency: $1.50, €2, £10.50 (also handles negative: -$5.50)
    private val CURRENCY_REGEX = Regex("""(-?)([$€£])(\d+(?:[.,]\d+)?)""")
    
    // Ordinals: 21st, 2nd, 3rd, 4th
    private val ORDINAL_REGEX = Regex("""\b(\d+)(st|nd|rd|th)\b""", RegexOption.IGNORE_CASE)
    
    // Percentages: 50%, -50%, 3.14% (MUST be before DECIMAL_REGEX to match entire pattern)
    private val PERCENTAGE_REGEX = Regex("""(-?)(\d+(?:\.\d+)?)%""")
    
    // Decimals: 3.14, 0.5
    private val DECIMAL_REGEX = Regex("""\b(\d+)\.(\d+)\b""")
    
    // Fractions: 1/2, 2/3
    private val FRACTION_REGEX = Regex("""\b(\d+)/(\d+)\b""")
    
    // Leading zeros: phone numbers, codes
    private val LEADING_ZERO_REGEX = Regex("""\b(0\d+)\b""")
    
    // Phone number patterns: "0123 4567", "555-1234", "01 23 45 67"
    private val PHONE_PATTERN_REGEX = Regex("""\b(\d{3,4})[ -](\d{3,4})\b""")
    
    // Number with commas: 1,234
    private val NUMBER_COMMAS_REGEX = Regex("""\b(\d{1,3}(?:,\d{3})+)\b""")
    
    // Pure numbers (cardinals) - including negative
    private val NUMBER_REGEX = Regex("""(-?)\b(\d+)\b""")
    
    /**
     * Detects various number formats in text and converts them to verbal form.
     * Applies conversions in priority order: currency → year → ordinal → percentage → decimal → fraction → leading_zero → phone → cardinals
     */
    fun detectAndConvert(text: String): String {
        var result = text
        
        // 1. Currency conversion (highest priority)
        result = CURRENCY_REGEX.replace(result) { m ->
            val negative = m.groupValues[1]
            val symbol = m.groupValues[2]
            val numberStr = m.groupValues[3].replace(",", "")
            val value = numberStr.toDoubleOrNull() ?: return@replace m.value
            val intPart = value.toLong()
            val frac = ((value - intPart) * 100).toInt()
            
            val (majorSingular, majorPlural) = when (symbol) {
                "$" -> "dollar" to "dollars"
                "€" -> "euro" to "euros"
                "£" -> "pound" to "pounds"
                else -> return@replace m.value
            }
            
            val (minorSingular, minorPlural) = when (symbol) {
                "$", "€" -> "cent" to "cents"
                "£" -> "penny" to "pence"
                else -> return@replace m.value
            }
            
            val prefix = if (negative == "-") "minus " else ""
            val major = if (intPart == 1L) majorSingular else majorPlural
            val words = when {
                intPart == 0L && frac > 0 -> "${frac.toLong().let { if (it == 1L) minorSingular else minorPlural }}"
                frac == 0 -> "${Num2Words.convert(intPart)} $major"
                else -> "${Num2Words.convert(intPart)} $major ${Num2Words.convert(frac.toLong())} ${if (frac == 1) minorSingular else minorPlural}"
            }
            "$prefix$words"
        }
        
        // 2. Year conversion (before ordinal/cardinal to avoid conflicts)
        result = YEAR_REGEX.replace(result) { m ->
            val year = m.groupValues[1].toInt()
            Num2Words.convertYear(year)
        }
        
        // 3. Ordinal conversion
        result = ORDINAL_REGEX.replace(result) { m ->
            val num = m.groupValues[1].toLongOrNull() ?: return@replace m.value
            Num2Words.toOrdinalWords(num)
        }
        
        // 4. Percentage conversion (MUST be before decimal to prevent DECIMAL_REGEX from matching "3.14" in "3.14%")
        result = PERCENTAGE_REGEX.replace(result) { m ->
            val sign = if (m.groupValues[1] == "-") "minus " else ""
            val numStr = m.groupValues[2].replace(",", "")
            
            // Try to parse as number
            val numValue = numStr.toDoubleOrNull()
            val words = when {
                numValue == null -> numStr
                numValue == numValue.toLong().toDouble() -> {
                    // Integer-like percentage
                    Num2Words.convert(numValue.toLong())
                }
                else -> {
                    // Decimal percentage: "3.14" -> "three point one four"
                    val intPart = numValue.toLong()
                    val fracStr = ((numValue - intPart) * 100).toInt().toString()
                    val lhs = Num2Words.convert(intPart)
                    val rhs = fracStr.map { c -> Num2Words.convert(c.digitToInt().toLong()) }.joinToString(" ")
                    "$lhs point $rhs"
                }
            }
            "${sign}${words} percent"
        }
        
        // 5. Decimal conversion (after percentage to avoid matching "3.14" in "3.14%")
        result = DECIMAL_REGEX.replace(result) { m ->
            val left = m.groupValues[1]
            val right = m.groupValues[2]
            val lhs = Num2Words.convert(left.toLong())
            val rhs = right.map { c -> Num2Words.convert(c.digitToInt().toLong()) }.joinToString(" ")
            "$lhs point $rhs"
        }
        
        // 6. Fraction conversion
        result = FRACTION_REGEX.replace(result) { m ->
            val num = m.groupValues[1].toLong()
            val denom = m.groupValues[2].toLong()
            Num2Words.convertFraction(num, denom)
        }
        
        // 7. Phone number patterns (digit sequences separated by space or hyphen)
        // MUST be before LEADING_ZERO to prevent splitting phone numbers
        result = PHONE_PATTERN_REGEX.replace(result) { match ->
            val first = match.groupValues[1]
            val second = match.groupValues[2]
            // Convert both parts digit-by-digit
            val firstDigits = first.map { c -> Num2Words.convert(c.digitToInt().toLong()) }.joinToString(" ")
            val secondDigits = second.map { c -> Num2Words.convert(c.digitToInt().toLong()) }.joinToString(" ")
            "$firstDigits $secondDigits"
        }
        
        // 8. Leading zero sequences (phone numbers, codes) - digit-by-digit
        result = LEADING_ZERO_REGEX.replace(result) { match ->
            val numStr = match.groupValues[1]
            numStr.map { c -> Num2Words.convert(c.digitToInt().toLong()) }.joinToString(" ")
        }
        
        // 9. Numbers with commas (cardinals)
        result = NUMBER_COMMAS_REGEX.replace(result) { m ->
            val numStr = m.groupValues[1].replace(",", "")
            val num = numStr.toLongOrNull() ?: return@replace m.value
            Num2Words.convert(num)
        }
        
        // 10. Remaining cardinal numbers (including negative)
        result = NUMBER_REGEX.replace(result) { m ->
            val negative = m.groupValues[1]
            val numStr = m.groupValues[2]
            // Avoid massive numbers
            if (numStr.length < 18) {
                val num = numStr.toLongOrNull() ?: return@replace m.value
                val prefix = if (negative == "-") "minus " else ""
                "$prefix${Num2Words.convert(num)}"
            } else {
                m.value
            }
        }
        
        return result
    }
}