package com.nekospeak.tts.engine.misaki

import java.text.Normalizer
import java.util.Locale

/**
 * Faithful port of upstream `misaki/vi_cleaner/` (cleaner.py + its 12 sibling modules).
 *
 * The pipeline is exactly:
 *
 * ```
 * collapse_whitespace -> " " + text + " " -> NFC
 *   -> expand_abbreviations -> expand_roman_numbers -> expand_acronyms
 *   -> expand_date_time -> expand_measurement_units -> expand_currency
 *   -> expand_number -> expand_letter -> normalize_splash -> remove_left_hyphen
 *   -> collapse_whitespace -> "tháng bốn"→"tháng tư" -> lowercase
 * ```
 *
 * Every dictionary and every regex is loaded from tables dumped by executing
 * upstream (`scripts/g2p/gen_vi_fixtures.py`); see [ViData].
 */
class ViCleaner(
    private val data: ViData,
    private val cleanAbbr: Boolean = true,
    private val cleanAcronym: Boolean = true,
) {
    private val r = data.regexes

    /** `\b<key>\b` with re.IGNORECASE, in upstream dict order, for acronym exceptions. */
    private val acronymPairs: List<Pair<Regex, String>> =
        data.acronyms.map { (key, value) -> unicodeRegex("(?Ui)\\b$key\\b") to value }

    // ------------------------------------------------------------------ #
    // entry point
    // ------------------------------------------------------------------ #

    fun cleanText(text: String): String {
        var t = collapseWhitespace(text)
        t = " $t "
        t = Normalizer.normalize(t, Normalizer.Form.NFC)

        if (cleanAbbr) t = expandAbbreviations(t)
        t = expandRomanNumbers(t)
        if (cleanAcronym) t = expandAcronyms(t)
        t = expandDate(t)
        t = expandTime(t)
        t = expandMeasurements(t)
        t = expandCurrency(t)
        t = expandNumbers(t)
        t = expandLetters(t)

        t = r.getValue("slash").replace(t, " trên ")
        t = r.getValue("left_hyphen").replace(t) { it.groupValues[1] + " " + it.groupValues[3] }
        t = collapseWhitespace(t)
        t = r.getValue("thang_bon").replace(t, "tháng tư")
        t = t.lowercase(Locale.ROOT)
        return t
    }

    // ------------------------------------------------------------------ #
    // cleaner.py
    // ------------------------------------------------------------------ #

    private fun collapseWhitespace(text: String): String {
        var t = r.getValue("collapse_whitespace").replace(text) { it.groupValues[1] }
        t = r.getValue("punctutations").replace(t) { it.groupValues[2] }
        t = r.getValue("opening_brackets").replace(t) { it.groupValues[2] + it.groupValues[1] }
        t = r.getValue("collapse_whitespace").replace(t) { it.groupValues[1] }
        t = r.getValue("collapse_whitespace_tabs").replace(t, " ")
        return t.trim()
    }

    // ------------------------------------------------------------------ #
    // abbreviation_vi.py
    // ------------------------------------------------------------------ #

    private fun expandAbbreviations(text: String): String {
        var t = r.getValue("percent").replace(text, " phần trăm")
        t = t.replace("&", " và ")
        t = t.replace("@", " a còng ")
        t = t.replace("+", " cộng ")
        t = t.replace("//", " xuyệt ")
        t = r.getValue("url").replace(t) { it.groupValues[1] + " chấm " + it.groupValues[2] }
        t =
            r.getValue("abbreviations_combine").replace(t) { m ->
                val key = m.value.replace(".", "\\.").lowercase(Locale.ROOT)
                data.abbreviations[key] ?: m.value
            }
        return t
    }

    // ------------------------------------------------------------------ #
    // roman_number_vi.py
    // ------------------------------------------------------------------ #

    private fun expandRomanNumbers(text: String): String {
        var t = r.getValue("roman_true_letter").replace(text) { it.value.lowercase(Locale.ROOT) }
        t =
            r.getValue("roman_number").replace(t) { m ->
                val num = m.value.trim().trimEnd()
                var result = 0
                for (i in num.indices) {
                    val value = ROMAN_NUMERALS.getValue(num[i])
                    result +=
                        if (i + 1 == num.length || value >= ROMAN_NUMERALS.getValue(num[i + 1])) {
                            value
                        } else {
                            -value
                        }
                }
                if (result > 39) num else " " + ViNumberWords.n2w(result.toString()) + " "
            }
        return t
    }

    // ------------------------------------------------------------------ #
    // acronym_vi.py
    // ------------------------------------------------------------------ #

    private fun expandAcronyms(text: String): String {
        var t = text
        for ((regex, value) in acronymPairs) t = regex.replace(t) { value }
        t =
            r.getValue("acronym").replace(t) { m ->
                val group = m.groupValues[1]
                if (group in data.hardcodedAcronyms) {
                    m.value.toList().joinToString("  ")
                } else {
                    group
                }
            }
        return t
    }

    // ------------------------------------------------------------------ #
    // datestime_vi.py
    // ------------------------------------------------------------------ #

    private fun expandDate(text: String): String {
        var t = text
        t =
            r.getValue("date_quarter").replace(t) { m ->
                val space = m.groupValues[2]
                val quarter = removePrefixZero(m.groupValues[3])
                val separator = m.groupValues[5]
                val year = removePrefixZero(m.groupValues[6])
                val suffix = m.groupValues[7]
                val quarterString =
                    try {
                        ViNumberWords.n2wVietnamNumber(quarter)
                    } catch (_: Exception) {
                        expandRomanNumbers(quarter)
                    }
                if (quarter !in ROMAN_QUARTERS) {
                    val valid = quarter.toIntOrNull()?.let { it in 1..4 } ?: false
                    if (!valid || space == separator) return@replace m.value
                }
                space + " quý " + quarterString + " năm " + ViNumberWords.n2wVietnamNumber(year) + suffix + " "
            }
        t =
            r.getValue("date_range_month_year").replace(t) { m ->
                val space = m.groupValues[2]
                val monthStart = removePrefixZero(m.groupValues[3])
                val hypen = m.groupValues[4]
                val monthEnd = removePrefixZero(m.groupValues[5])
                val separator = m.groupValues[6]
                val year = removePrefixZero(m.groupValues[7])
                val suffix = m.groupValues[8]
                if (!isValidDate(1, monthStart.toInt()) ||
                    !isValidDate(1, monthEnd.toInt()) ||
                    hypen == separator
                ) {
                    return@replace m.value
                }
                space + " tháng " + ViNumberWords.n2wVietnamNumber(monthStart) +
                    " đến tháng " + ViNumberWords.n2wVietnamNumber(monthEnd) +
                    " năm " + ViNumberWords.n2wVietnamNumber(year) + suffix + " "
            }
        t =
            r.getValue("date_full_range").replace(t) { m ->
                val space = m.groupValues[2]
                val dayStart = removePrefixZero(m.groupValues[3])
                val dayEnd = removePrefixZero(m.groupValues[5])
                val month = removePrefixZero(m.groupValues[7])
                val year = removePrefixZero(m.groupValues[9])
                val suffix = m.groupValues[10]
                if (!isValidDate(dayStart.toInt(), month.toInt()) ||
                    !isValidDate(dayEnd.toInt(), month.toInt())
                ) {
                    return@replace m.value
                }
                space + " ngày " + ViNumberWords.n2wVietnamNumber(dayStart) +
                    " đến ngày " + ViNumberWords.n2wVietnamNumber(dayEnd) +
                    " tháng " + ViNumberWords.n2wVietnamNumber(month) +
                    " năm " + ViNumberWords.n2wVietnamNumber(year) + suffix + " "
            }
        t =
            r.getValue("date_full").replace(t) { m ->
                val space = m.groupValues[2]
                val day = removePrefixZero(m.groupValues[3])
                val separator1 = m.groupValues[4]
                val month = removePrefixZero(m.groupValues[5])
                val year = removePrefixZero(m.groupValues[7])
                val suffix = m.groupValues[8]
                if (!isValidDate(day.toInt(), month.toInt()) || m.groupValues[1] == separator1) {
                    return@replace m.value
                }
                space + " ngày " + ViNumberWords.n2wVietnamNumber(day) +
                    " tháng " + ViNumberWords.n2wVietnamNumber(month) +
                    " năm " + ViNumberWords.n2wVietnamNumber(year) + suffix + " "
            }
        t =
            r.getValue("date_month_year").replace(t) { m ->
                val space = m.groupValues[2]
                val month = removePrefixZero(m.groupValues[3])
                val separator = m.groupValues[4]
                val year = removePrefixZero(m.groupValues[5])
                val suffix = m.groupValues[6]
                if (!isValidDate(1, month.toInt()) || space == separator) return@replace m.value
                space + " tháng " + ViNumberWords.n2wVietnamNumber(month) +
                    " năm " + ViNumberWords.n2wVietnamNumber(year) + suffix + " "
            }
        t =
            r.getValue("date_range_day_month").replace(t) { m ->
                val space = m.groupValues[2]
                val dayStart = removePrefixZero(m.groupValues[3])
                val dayEnd = removePrefixZero(m.groupValues[5])
                val month = removePrefixZero(m.groupValues[7])
                val suffix = m.groupValues[8]
                if (!isValidDate(dayStart.toInt(), month.toInt()) ||
                    !isValidDate(dayEnd.toInt(), month.toInt())
                ) {
                    return@replace m.value
                }
                space + " ngày " + ViNumberWords.n2wVietnamNumber(dayStart) +
                    " đến ngày " + ViNumberWords.n2wVietnamNumber(dayEnd) +
                    " tháng " + ViNumberWords.n2wVietnamNumber(month) + suffix + " "
            }
        t =
            r.getValue("date_day_month").replace(t) { m ->
                var prefix = m.groupValues[1]
                val space = m.groupValues[2]
                val day = removePrefixZero(m.groupValues[3])
                val separator = m.groupValues[4]
                val month = removePrefixZero(m.groupValues[5])
                val suffix = m.groupValues[6]
                if (prefix != "ngày") prefix += " ngày"
                if (!isValidDate(day.toInt(), month.toInt()) || space == separator) {
                    return@replace m.value
                }
                space + prefix + space + ViNumberWords.n2wVietnamNumber(day) +
                    " tháng " + ViNumberWords.n2wVietnamNumber(month) + suffix + " "
            }
        return t
    }

    private fun expandTime(text: String): String {
        var t =
            r.getValue("time_full").replace(text) { m ->
                var prefix = m.groupValues[1]
                val hour = removePrefixZero(m.groupValues[2])
                val minute = removePrefixZero(m.groupValues[4])
                val second = removePrefixZero(m.groupValues[6])
                val endingSpace = m.groupValues[8]
                if (!isValidTime(hour.toInt(), minute.toInt(), second.toInt())) {
                    return@replace m.value
                }
                prefix + " " + ViNumberWords.n2wVietnamNumber(hour) +
                    " giờ " + ViNumberWords.n2wVietnamNumber(minute) +
                    " phút " + ViNumberWords.n2wVietnamNumber(second) +
                    " giây" + endingSpace + " "
            }
        t =
            r.getValue("time").replace(t) { m ->
                val prefix = m.groupValues[1]
                val hour = removePrefixZero(m.groupValues[2])
                val minute = removePrefixZero(m.groupValues[4])
                val endingSpace = m.groupValues[6]
                if (!isValidTime(hour.toInt(), minute.toInt())) return@replace m.value
                prefix + " " + ViNumberWords.n2wVietnamNumber(hour) +
                    " giờ " + ViNumberWords.n2wVietnamNumber(minute) +
                    " phút" + endingSpace + " "
            }
        return t
    }

    // ------------------------------------------------------------------ #
    // measurement_vi.py
    // ------------------------------------------------------------------ #

    private fun expandMeasurements(text: String): String {
        var t =
            r.getValue("measurement_splash").replace(text) { m ->
                val prefix = m.groupValues[1]
                val measure1 = data.measurements.getValue(m.groupValues[2])
                val measure2 = data.measurements.getValue(m.groupValues[4])
                val suffix = m.groupValues[5]
                prefix + " " + measure1 + " trên " + measure2 + suffix
            }
        t =
            r.getValue("measurement").replace(t) { m ->
                val prefix = m.groupValues[1]
                val measure = m.groupValues[2]
                val suffix = m.groupValues[3]
                if (measure.length == 1 && !prefix[0].isDigit()) {
                    m.value
                } else {
                    prefix + " " + data.measurements.getValue(measure) + " " + suffix
                }
            }
        return t
    }

    // ------------------------------------------------------------------ #
    // currency_vi.py
    // ------------------------------------------------------------------ #

    private fun expandCurrency(text: String): String =
        r.getValue("currency").replace(text) { m ->
            val prefix = m.groupValues[1]
            val currency = m.groupValues[2]
            val suffix = m.groupValues[3]
            if (currency == "Đ" && suffix == ".") {
                m.value
            } else if (suffix == currency || prefix == currency) {
                m.value
            } else {
                val mapped =
                    when {
                        currency.lowercase(Locale.ROOT) == "$" -> {
                            data.currency[BACKSLASH_DOLLAR] ?: data.currency.getValue("$")
                        }

                        data.currency.containsKey(currency.lowercase(Locale.ROOT)) -> {
                            data.currency.getValue(currency.lowercase(Locale.ROOT))
                        }

                        else -> {
                            currency
                        }
                    }
                prefix + mapped + suffix
            }
        }

    // ------------------------------------------------------------------ #
    // numberical_vi.py
    // ------------------------------------------------------------------ #

    private fun expandNumbers(text: String): String {
        var t =
            r.getValue("number_special_ordinal").replace(text) { m ->
                val prefix = m.groupValues[1]
                val space = m.groupValues[2]
                when (m.groupValues[3]) {
                    "1" -> prefix + space + "nhất"
                    "4" -> prefix + space + "tư"
                    else -> prefix + space + ViNumberWords.n2w(m.groupValues[3])
                }
            }
        t =
            r.getValue("number_multiply").replace(t) { m ->
                ViNumberWords.n2w(m.groupValues[1]) + " nhân " + ViNumberWords.n2w(m.groupValues[3])
            }
        t =
            r.getValue("number_range").replace(t) { m ->
                val prefix0 = m.groupValues[1]
                val prefix1 = m.groupValues[2]
                val negative1 = m.groups[3]?.value
                var numberStart = m.groupValues[4]
                val negative2 = m.groups[6]?.value
                var numberEnd = m.groupValues[7]
                val ending = m.groupValues[8]
                if (prefix1.isNotEmpty() && prefix1[0] in data.vietnameseSet) {
                    m.value
                } else {
                    if (negative1 == "-") numberStart = "-$numberStart"
                    if (negative2 == "-") numberEnd = "-$numberEnd"
                    prefix0 + prefix1 + ViNumberWords.n2w(numberStart) +
                        " đến " + ViNumberWords.n2w(numberEnd) + ending
                }
            }
        t = r.getValue("number_phone").replace(t) { m -> ViNumberWords.n2wSingle(m.value.trim()) }
        t =
            r.getValue("number").replace(t) { m ->
                val prefix = m.groupValues[1]
                val negative = m.groups[2]?.value
                var number = removePrefixZero(m.groupValues[3])
                if (prefix.isNotEmpty() && prefix[0] in data.vietnameseSet) {
                    prefix + " " + (negative ?: "") + ViNumberWords.n2w(number) + " "
                } else {
                    if (negative == "-") number = "-$number"
                    prefix + " " + ViNumberWords.n2w(number) + " "
                }
            }
        return t
    }

    // ------------------------------------------------------------------ #
    // letter_vi.py
    // ------------------------------------------------------------------ #

    private fun expandLetters(text: String): String =
        r.getValue("letter").replace(text) { m ->
            val leading = m.groups[1]?.value ?: ""
            val quote1 = m.groups[3]?.value ?: ""
            val char = m.groupValues[4]
            val trailing = m.groups[5]?.value
            if (trailing != null && trailing.isNotEmpty() && trailing[0] in data.vietnameseSet) {
                m.value
            } else {
                val lower = char.lowercase(Locale.ROOT)
                val trailingText = if (trailing == ".") "" else (trailing ?: "")
                val mapped = data.letters[lower]
                if (mapped != null) {
                    leading + " " + quote1 + mapped + trailingText + " "
                } else {
                    m.value
                }
            }
        }

    // ------------------------------------------------------------------ #
    // helpers
    // ------------------------------------------------------------------ #

    private fun removePrefixZero(text: String): String {
        var t = text.trim().trimEnd()
        while (t.isNotEmpty() && t[0] == '0' && (t.length > 1 && t[1] != ',')) {
            t = t.substring(1)
        }
        return if (t.isNotEmpty()) t else "0"
    }

    private fun isValidDate(
        day: Int,
        month: Int,
    ): Boolean = month in 1..12 && day in 1..DAY_IN_MONTH[month - 1]

    private fun isValidTime(
        hour: Int,
        minute: Int,
        second: Int = 0,
    ): Boolean = hour in 0..23 && minute in 0..59 && second in 0..59

    private companion object {
        const val BACKSLASH_DOLLAR = "\\" + "$"

        val ROMAN_NUMERALS =
            mapOf(
                'I' to 1,
                'V' to 5,
                'X' to 10,
                'L' to 50,
                'C' to 100,
                'D' to 500,
                'M' to 1000,
            )

        val ROMAN_QUARTERS = listOf("I", "II", "III", "IV")
        val DAY_IN_MONTH = listOf(31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
    }
}
