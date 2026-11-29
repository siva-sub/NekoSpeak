package com.nekospeak.tts.engine.misaki

/**
 * Faithful port of upstream Misaki's Num2Words (partial).
 * Reference: https://github.com/hexgrad/misaki/blob/main/misaki/en.py
 *
 * Converts numbers to English words for G2P processing.
 * The Python version uses the `num2words` library; this is a self-contained
 * Kotlin implementation covering cardinal, ordinal, and year forms.
 */
object Num2Words {
    private val ONES =
        arrayOf(
            "",
            "one",
            "two",
            "three",
            "four",
            "five",
            "six",
            "seven",
            "eight",
            "nine",
            "ten",
            "eleven",
            "twelve",
            "thirteen",
            "fourteen",
            "fifteen",
            "sixteen",
            "seventeen",
            "eighteen",
            "nineteen",
        )

    private val TENS =
        arrayOf(
            "",
            "",
            "twenty",
            "thirty",
            "forty",
            "fifty",
            "sixty",
            "seventy",
            "eighty",
            "ninety",
        )

    private val THOUSANDS =
        arrayOf(
            "",
            "thousand",
            "million",
            "billion",
            "trillion",
            "quadrillion",
            "quintillion",
        )

    private val ORDINALS =
        mapOf(
            "one" to "first",
            "two" to "second",
            "three" to "third",
            "four" to "fourth",
            "five" to "fifth",
            "six" to "sixth",
            "seven" to "seventh",
            "eight" to "eighth",
            "nine" to "ninth",
            "ten" to "tenth",
            "eleven" to "eleventh",
            "twelve" to "twelfth",
            "thirteen" to "thirteenth",
            "fourteen" to "fourteenth",
            "fifteen" to "fifteenth",
            "sixteen" to "sixteenth",
            "seventeen" to "seventeenth",
            "eighteen" to "eighteenth",
            "nineteen" to "nineteenth",
            "twenty" to "twentieth",
            "thirty" to "thirtieth",
            "forty" to "fortieth",
            "fifty" to "fiftieth",
            "sixty" to "sixtieth",
            "seventy" to "seventieth",
            "eighty" to "eightieth",
            "ninety" to "ninetieth",
            "hundred" to "hundredth",
            "thousand" to "thousandth",
            "million" to "millionth",
            "billion" to "billionth",
        )

    private val TENS_SET = setOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

    fun convert(number: Double): String = convert(number.toLong())

    fun convert(number: Int): String = convert(number.toLong())

    fun convert(number: Long): String {
        if (number == 0L) return "zero"
        var i = 0
        var words = ""
        var num = number
        if (number < 0) {
            num = -number
            words += "minus "
        }
        while (num > 0) {
            if (num % 1000 != 0L) {
                words = helper(num % 1000) + THOUSANDS[i] + " " + words
            }
            num /= 1000
            i++
        }
        return words.trim()
    }

    /**
     * Convert a number to its ordinal form (1st, 2nd, 3rd, ...)
     */
    fun toOrdinal(number: Long): String {
        val cardinal = convert(number)
        return toOrdinal(cardinal)
    }

    fun toOrdinal(cardinal: String): String {
        // Try direct mapping first
        ORDINALS[cardinal]?.let { return it }
        // Handle compound forms: "twenty three" → "twenty-third"
        if (cardinal.contains(" ")) {
            val parts = cardinal.split(" ")
            val last = parts.last()
            val beforeLast = if (parts.size >= 2) parts[parts.size - 2] else ""
            val ordLast = ORDINALS[last] ?: (last + "th")
            val separator = if (TENS_SET.contains(beforeLast)) "-" else " "
            return parts.dropLast(1).joinToString(" ") + separator + ordLast
        }
        // Handle forms ending in "y": "twenty" → "twentieth"
        if (cardinal.endsWith("y")) {
            return cardinal.dropLast(1) + "ieth"
        }
        // Default: append "th"
        return cardinal + "th"
    }

    fun toOrdinalWords(number: Long): String = toOrdinal(number)

    /**
     * Convert a 4-digit number to year form: 2026 → "twenty twenty six"
     */
    fun toYear(number: Long): String {
        if (number < 1000 || number > 9999) return convert(number)

        // Year 2000-2099 handling
        if (number in 2000..2099) {
            return if (number == 2000L) {
                "two thousand"
            } else {
                "two thousand " + convert(number % 100)
            }
        }

        val thousands = (number / 100).toInt()
        val hundreds = (number % 100).toInt()
        return if (hundreds == 0) {
            convert(thousands.toLong()) + " hundred"
        } else if (hundreds < 10) {
            convert(thousands.toLong()) + " oh " + convert(hundreds.toLong())
        } else {
            convert(thousands.toLong()) + " " + convert(hundreds.toLong())
        }
    }

    fun convertYear(year: Int): String = toYear(year.toLong())

    /**
     * Convert a fraction to words: 2/3 → "two thirds"
     */
    fun convertFraction(
        num: Long,
        denom: Long,
    ): String {
        val numWord = convert(num)
        val denomWord =
            when (denom) {
                2L -> {
                    if (num == 1L) "half" else "halves"
                }

                4L -> {
                    if (num == 1L) "quarter" else "quarters"
                }

                else -> {
                    val ord = toOrdinal(denom)
                    if (num == 1L) ord else "${ord}s"
                }
            }
        return "$numWord $denomWord"
    }

    /**
     * Convert a floating point number to words: 3.14 → "three point one four"
     */
    fun toFloat(number: Double): String {
        val parts = number.toString().split(".")
        if (parts.size != 2) return convert(number.toLong())
        val intPart = convert(parts[0].toLong())
        val decDigits = parts[1].map { convert(it.digitToInt().toLong()) }.joinToString(" ")
        return "$intPart point $decDigits"
    }

    private fun helper(num: Long): String =
        when {
            num == 0L -> ""
            num < 20 -> ONES[num.toInt()] + " "
            num < 100 -> TENS[num.toInt() / 10] + " " + helper(num % 10)
            else -> ONES[num.toInt() / 100] + " hundred " + helper(num % 100)
        }
}
