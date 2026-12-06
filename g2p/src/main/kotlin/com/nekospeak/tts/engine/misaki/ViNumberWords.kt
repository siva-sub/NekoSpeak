package com.nekospeak.tts.engine.misaki

/**
 * The two distinct Vietnamese number-to-word converters upstream uses.
 *
 * misaki ships its own `vi_cleaner/num2vi.py` (used by the roman-numeral, ordinal,
 * range, phone and plain-number expansions) and `vi_cleaner/datestime_vi.py`
 * additionally imports the *different* `vietnam_number.number2word.n2w` package
 * for dates, times and quarters. They word numbers differently (e.g. `1000` is
 * `một nghìn không trăm` vs `một nghìn`), so both are ported here verbatim.
 */
internal object ViNumberWords {
    private val units =
        mapOf(
            '0' to "không",
            '1' to "một",
            '2' to "hai",
            '3' to "ba",
            '4' to "bốn",
            '5' to "năm",
            '6' to "sáu",
            '7' to "bảy",
            '8' to "tám",
            '9' to "chín",
        )

    // ------------------------------------------------------------------ #
    // misaki/vi_cleaner/num2vi.py
    // ------------------------------------------------------------------ #

    fun n2w(number: String): String = n2wLargeNum2vi(preProcessNum2vi(number))

    fun n2wSingle(number: String): String {
        var n = number
        if (n.length >= 3 && n.substring(0, 3) == "+84") n = n.replace("+84", "0")
        return preProcessNum2vi(n).map { units[it] }.joinToString(" ")
    }

    private fun preProcessNum2vi(number: String): String {
        var clean = number
        for (ch in listOf(' ', '-', '.', ',')) clean = clean.replace(ch.toString(), "")
        require(clean.isNotEmpty() && clean.all { it.isDigit() }) {
            "input is not a numeric string: $number"
        }
        val digitsOnly = clean.filter { it in units }
        require(digitsOnly.isNotEmpty()) { "invalid number: $number" }
        return digitsOnly
    }

    private fun n2wHundredsNum2vi(numbers: String): String {
        if (numbers.length <= 1) return units[numbers[0]].toString()

        val reversed = numbers.reversed()
        val total = MutableList(reversed.length) { "" }
        for (e in reversed.indices) {
            total[e] =
                when (e) {
                    0 -> units[reversed[e]].toString()
                    1 -> units[reversed[e]].toString() + " mươi "
                    2 -> units[reversed[e]].toString() + " trăm "
                    else -> ""
                }
        }

        for (idx in total.indices) {
            val value = total[idx]
            if (idx == 0 && value == "không") {
                if (total[1] == "không mươi ") total[1] = ""
                total[0] = ""
            }
            if (idx == 0 && value == "một") {
                if (total[1] != "một mươi " && total[1] != "không mươi ") total[0] = "mốt"
            }
            if (idx == 0 && value == "năm") {
                if (total[1] != "không mươi ") total[0] = "lăm"
            }
            if (value == "không mươi ") total[idx] = "lẻ "
            if (value == "một mươi ") total[idx] = "mười "
        }
        return total.reversed().joinToString("").trim()
    }

    private fun n2wLargeNum2vi(numbers: String): String {
        val chunks = numbers.reversed().chunked(3)
        val total = mutableListOf<String>()
        for (e in chunks.indices) {
            when (e) {
                0 -> total.add(n2wHundredsNum2vi(chunks[0].reversed()))
                1 -> total.add(n2wHundredsNum2vi(chunks[1].reversed()) + " nghìn ")
                2 -> total.add(n2wHundredsNum2vi(chunks[2].reversed()) + " triệu ")
                3 -> total.add(n2wHundredsNum2vi(chunks[3].reversed()) + " tỷ ")
            }
        }
        return total.reversed().joinToString("").trim()
    }

    // ------------------------------------------------------------------ #
    // vietnam_number.number2word.n2w
    // ------------------------------------------------------------------ #

    fun n2wVietnamNumber(number: String): String = n2wLargeVietnam(preProcessVietnamNumber(number))

    private fun preProcessVietnamNumber(number: String): String {
        val clean = number.filterNot { isAsciiLetter(it) || isAsciiPunctuation(it) || it.isWhitespace() }
        require(clean.all { it.code < 128 }) { "not ascii: $number" }
        require(clean.all { it.isDigit() }) { "not decimal: $number" }
        return clean
    }

    private fun isAsciiLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

    private fun isAsciiPunctuation(c: Char): Boolean = c.code < 128 && c in ASCII_PUNCTUATION

    private val ASCII_PUNCTUATION = "!\"#\$%&'()*+,-./:;<=>?@[\\]^_`{|}~".toSet()

    private fun n2wHundredsVietnam(numbers: String): String {
        if (numbers.length == 1) return units[numbers[0]].toString()

        // Python: numbers[:-4:-1] -> reverse of the last up-to-3 characters.
        val reversedHundreds = numbers.reversed()
        val total = mutableListOf<String>()
        for ((position, digit) in reversedHundreds.withIndex()) {
            total.add(units[digit].toString() + POSITION_UNITS[position])
        }

        var digitUnit: String
        var digitTens: String
        var digitsHundred = ""
        if (numbers.length == 3) {
            digitUnit = total[0]
            digitTens = total[1]
            digitsHundred = total[2]
        } else {
            digitUnit = total[0]
            digitTens = total[1]
        }

        if (digitTens == "không mươi ") {
            if (digitUnit == "không") digitTens = "" else digitTens = "lẽ "
        } else if (digitTens == "một mươi ") {
            digitTens = "mười "
        }

        if (digitUnit == "không") {
            digitUnit = ""
        } else if (digitUnit == "một" && digitTens !in SPECIAL_TENS) {
            digitUnit = "mốt"
        } else if (digitUnit == "năm" && digitTens != "lẽ ") {
            digitUnit = "lăm"
        }

        return (digitsHundred + digitTens + digitUnit).trimEnd()
    }

    private val POSITION_UNITS = listOf("", " mươi ", " trăm ")
    private val SPECIAL_TENS = setOf("mười ", "lẽ ")
    private val SCALE_LABELS = listOf("", " nghìn", " triệu", " tỷ")

    private fun n2wLargeVietnam(numbers: String): String {
        val total = mutableListOf<String>()
        for ((groupIndex, group) in chunkFromRight(numbers, 3).withIndex()) {
            if (group == "000") continue
            total.add(n2wHundredsVietnam(group) + buildScaleLabel(groupIndex))
        }
        total.reverse()
        return total.joinToString(" ")
    }

    private fun buildScaleLabel(groupIndex: Int): String {
        val baseLabelIndex = if (groupIndex == 0) 0 else ((groupIndex - 1) % 3 + 1)
        val baseLabel = SCALE_LABELS[baseLabelIndex]
        val tySuffixes = (groupIndex / 3) - (baseLabelIndex / 3)
        return baseLabel + " tỷ".repeat(tySuffixes)
    }

    private fun chunkFromRight(
        numericString: String,
        n: Int,
    ): List<String> {
        val result = mutableListOf<String>()
        var i = numericString.length
        while (i > 0) {
            val start = if (i > n) i - n else 0
            result.add(numericString.substring(start, i))
            i -= n
        }
        return result
    }
}
