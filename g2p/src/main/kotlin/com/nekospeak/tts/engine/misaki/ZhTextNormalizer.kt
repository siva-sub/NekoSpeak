package com.nekospeak.tts.engine.misaki

class ZhTextNormalizer(private val tradToSimp: (String) -> String) {

    private val punctuationMap = mapOf(
        '、' to ", ", '，' to "，", '。' to ". ", '．' to ". ", '！' to "! ", '：' to ": ",
        '；' to "; ", '？' to "? ", '«' to " \"", '»' to "\" ", '《' to " \"", '》' to "\" ",
        '「' to " \"", '」' to "\" ", '【' to " \"", '】' to "\" ", '（' to " (", '）' to ") "
    )

    private val symbolMap = mapOf(
        '/' to "每", '~' to "至", '～' to "至", '①' to "一", '②' to "二", '③' to "三",
        '④' to "四", '⑤' to "五", '⑥' to "六", '⑦' to "七", '⑧' to "八", '⑨' to "九",
        '⑩' to "十", 'α' to "阿尔法", 'β' to "贝塔", 'γ' to "伽玛", 'Γ' to "伽玛",
        'δ' to "德尔塔", 'Δ' to "德尔塔", 'θ' to "西塔", 'Θ' to "西塔", 'λ' to "拉姆达",
        'Λ' to "拉姆达", 'π' to "派", 'Π' to "派", 'ω' to "欧米伽", 'Ω' to "欧米伽",
        'ε' to "艾普西龙", 'ζ' to "捷塔", 'η' to "依塔", 'ι' to "艾欧塔", 'κ' to "喀帕",
        'μ' to "缪", 'ν' to "拗", 'ξ' to "克西", 'Ξ' to "克西", 'ο' to "欧米克伦",
        'ρ' to "肉", 'ς' to "西格玛", 'σ' to "西格玛", 'Σ' to "西格玛", 'τ' to "套",
        'υ' to "宇普西龙", 'φ' to "服艾", 'Φ' to "服艾", 'χ' to "器", 'ψ' to "普赛", 'Ψ' to "普赛"
    )

    private val measureMap = mapOf(
        "cm2" to "平方厘米", "cm²" to "平方厘米", "cm3" to "立方厘米", "cm³" to "立方厘米",
        "cm" to "厘米", "db" to "分贝", "ds" to "毫秒", "kg" to "千克", "km" to "千米",
        "m2" to "平方米", "m²" to "平方米", "m3" to "立方米", "m³" to "立方米",
        "ml" to "毫升", "m" to "米", "mm" to "毫米", "s" to "秒", "h" to "小时", "mg" to "毫克"
    )

    private val digitMap = mapOf(
        '0' to "零", '1' to "一", '2' to "二", '3' to "三", '4' to "四",
        '5' to "五", '6' to "六", '7' to "七", '8' to "八", '9' to "九"
    )

    private val units = listOf(
        15 to "千", 14 to "百", 13 to "十", 12 to "兆", 11 to "千", 10 to "百", 9 to "十",
        8 to "亿", 7 to "千", 6 to "百", 5 to "十", 4 to "万", 3 to "千", 2 to "百", 1 to "十"
    ).toMap()

    private val reDate = Regex("(\\d{4}|\\d{2})年((0?[1-9]|1[0-2])月)?(((0?[1-9])|((1|2)[0-9])|30|31)([日号]))?")
    private val reDate2 = Regex("(\\d{4})([- /.])(0[1-9]|1[012])\\2(0[1-9]|[12][0-9]|3[01])")
    private val reTimeRange = Regex("([0-1]?[0-9]|2[0-3]):([0-5][0-9])(:([0-5][0-9]))?(~|-)([0-1]?[0-9]|2[0-3]):([0-5][0-9])(:([0-5][0-9]))?")
    private val reTime = Regex("([0-1]?[0-9]|2[0-3]):([0-5][0-9])(:([0-5][0-9]))?")
    private val reTemperature = Regex("(-?)(\\d+(\\.\\d+)?)(°C|℃|度|摄氏度)")
    private val reFrac = Regex("(-?)(\\d+)/(\\d+)")
    private val rePercentage = Regex("(-?)(\\d+(\\.\\d+)?)%")
    private val reMobile = Regex("(?<!\\d)((\\+?86 ?)?1([38]\\d|5[0-35-9]|7[678]|9[89])\\d{8})(?!\\d)")
    private val reTelephone = Regex("(?<!\\d)((0(10|2[1-3]|[3-9]\\d{2})-?)?[1-9]\\d{6,7})(?!\\d)")
    private val reNationalUniform = Regex("(400)(-)?\\d{3}(-)?\\d{4}")
    private val reRange = Regex("((-?)((\\d+)(\\.\\d+)?)|(\\.(\\d+)))[-~]((-?)((\\d+)(\\.\\d+)?)|(\\.(\\d+)))")
    private val reInteger = Regex("(-)(\\d+)")
    private val reDecimalNum = Regex("(-?)((\\d+)(\\.\\d+))|(\\.(\\d+))")
    private val reDefaultNum = Regex("\\d{3}\\d*")
    private val reNumber = Regex("(-?)((\\d+)(\\.\\d+)?)|(\\.(\\d+))")
    private val rePositiveQuantifier = Regex("(\\d+)([多余几+])?(个|次|件|年|月|日|天|小时|分钟|秒|米|厘米|千米|公斤|吨|元|块|角|分)")

    fun normalize(text: String): String {
        if (text.isBlank()) return text

        var out = text.replace(" ", "")
        out = out.replace(Regex("[——《》【】<=>{}()（）#&@“”^_|…\\\\]"), "")
        out = tradToSimp(out)
        out = normalizeFullwidth(out)

        out = reDate.replace(out) { m -> replaceDate(m.groupValues) }
        out = reDate2.replace(out) { m -> replaceDate2(m.groupValues) }
        out = reTimeRange.replace(out) { m -> replaceTime(m.groupValues) }
        out = reTime.replace(out) { m -> replaceTime(m.groupValues) }
        out = reTemperature.replace(out) { m -> replaceTemperature(m.groupValues) }
        out = replaceMeasure(out)
        out = reFrac.replace(out) { m -> replaceFrac(m.groupValues) }
        out = rePercentage.replace(out) { m -> replacePercentage(m.groupValues) }
        out = reMobile.replace(out) { m -> phoneToString(m.value) }
        out = reTelephone.replace(out) { m -> phoneToString(m.value, mobile = false) }
        out = reNationalUniform.replace(out) { m -> phoneToString(m.value, mobile = false) }
        out = reRange.replace(out) { m -> replaceRange(m.groupValues) }
        out = reInteger.replace(out) { m -> "负" + num2Str(m.groupValues[2]) }
        out = reDecimalNum.replace(out) { m -> replaceNumber(m.groupValues) }
        out = rePositiveQuantifier.replace(out) { m -> replacePositiveQuantifier(m.groupValues) }
        out = reDefaultNum.replace(out) { m -> verbalizeDigit(m.value, altOne = true) }
        out = reNumber.replace(out) { m -> replaceNumber(m.groupValues) }

        out = applySymbols(out)

        out = mapPunctuation(out)
        out = out.replace(Regex("[-——《》【】<=>{}()（）#&@“”^_|…\\\\]"), "")
        return out.replace(Regex("\\s+"), " ").trim()
    }

    private fun normalizeFullwidth(text: String): String = buildString {
        for (raw in text) {
            when {
                raw == '\u3000' -> append(' ')
                raw.code in 0xFF01..0xFF5E -> append((raw.code - 0xFEE0).toChar())
                else -> append(raw)
            }
        }
    }

    private fun applySymbols(text: String): String = buildString {
        for (c in text) {
            val mapped = symbolMap[c]
            if (mapped != null) append(mapped) else append(c)
        }
    }

    private fun mapPunctuation(text: String): String = buildString {
        for (c in text) append(punctuationMap[c] ?: c.toString())
    }

    private fun replaceMeasure(text: String): String {
        var out = text
        for ((k, v) in measureMap) out = out.replace(k, v)
        return out
    }

    private fun replaceFrac(groups: List<String>): String {
        val sign = if (groups[1].isNotBlank()) "负" else ""
        val numerator = num2Str(groups[2])
        val denominator = num2Str(groups[3])
        return "${sign}${denominator}分之${numerator}"
    }

    private fun replacePercentage(groups: List<String>): String {
        val sign = if (groups[1].isNotBlank()) "负" else ""
        return sign + "百分之" + num2Str(groups[2])
    }

    private fun replacePositiveQuantifier(groups: List<String>): String {
        val number = num2Str(groups[1])
        val extra = when (groups[2]) {
            "+" -> "多"
            else -> groups[2]
        }
        return number + extra + groups[3]
    }

    private fun replaceRange(groups: List<String>): String {
        fun formatBound(raw: String): String {
            return if (raw.startsWith("-")) "负" + num2Str(raw.removePrefix("-")) else num2Str(raw)
        }

        val first = formatBound(groups[1])
        val second = formatBound(groups[8])
        return "${first}到${second}"
    }

    private fun replaceNumber(groups: List<String>): String {
        val sign = if (groups[1].isNotBlank()) "负" else ""
        val number = groups[2]
        val pureDecimal = groups.getOrNull(5).orEmpty()
        return if (pureDecimal.isNotBlank()) {
            num2Str(pureDecimal)
        } else {
            sign + num2Str(number)
        }
    }

    private fun replaceTemperature(groups: List<String>): String {
        val sign = if (groups[1].isNotBlank()) "零下" else ""
        val temperature = num2Str(groups[2])
        val unit = "度"
        return sign + temperature + unit
    }

    private fun replaceDate(groups: List<String>): String {
        val year = groups[1]
        val month = groups[3]
        val day = groups[5]
        val daySuffix = groups[9]
        val out = StringBuilder()
        if (year.isNotBlank()) out.append(verbalizeDigit(year)).append("年")
        if (month.isNotBlank()) out.append(verbalizeCardinal(month)).append("月")
        if (day.isNotBlank()) out.append(verbalizeCardinal(day)).append(daySuffix)
        return out.toString()
    }

    private fun replaceDate2(groups: List<String>): String {
        val year = groups[1]
        val month = groups[3]
        val day = groups[4]
        return verbalizeDigit(year) + "年" + verbalizeCardinal(month) + "月" + verbalizeCardinal(day) + "日"
    }

    private fun replaceTime(groups: List<String>): String {
        val isRange = groups.size > 8
        val hour = groups[1]
        val minute = groups[2]
        val second = groups.getOrNull(4).orEmpty()

        val out = StringBuilder()
        out.append(num2Str(hour)).append("点")
        if (minute.trimStart('0').isNotBlank()) {
            if (minute.toInt() == 30) out.append("半") else out.append(timeNum2Str(minute)).append("分")
        }
        if (second.isNotBlank() && second.trimStart('0').isNotBlank()) {
            out.append(timeNum2Str(second)).append("秒")
        }

        if (isRange) {
            val hour2 = groups[6]
            val minute2 = groups[7]
            val second2 = groups.getOrNull(9).orEmpty()
            out.append("至").append(num2Str(hour2)).append("点")
            if (minute2.trimStart('0').isNotBlank()) {
                if (minute2.toInt() == 30) out.append("半") else out.append(timeNum2Str(minute2)).append("分")
            }
            if (second2.isNotBlank() && second2.trimStart('0').isNotBlank()) {
                out.append(timeNum2Str(second2)).append("秒")
            }
        }
        return out.toString()
    }

    private fun timeNum2Str(numString: String): String {
        val base = num2Str(numString.trimStart('0'))
        return if (numString.startsWith('0')) "零$base" else base
    }

    private fun phoneToString(phone: String, mobile: Boolean = true): String {
        val parts = if (mobile) phone.trimStart('+').split(Regex("\\s+")) else phone.split("-")
        return parts.joinToString("，") { verbalizeDigit(it, altOne = true) }
    }

    private fun num2Str(value: String): String {
        if (value.isBlank()) return ""
        val integerDecimal = value.split('.')
        val integer = integerDecimal.getOrElse(0) { "" }
        val decimal = integerDecimal.getOrElse(1) { "" }.trimEnd('0')
        var result = verbalizeCardinal(integer)
        if (decimal.isNotBlank()) {
            if (result.isBlank()) result = "零"
            result += "点" + verbalizeDigit(decimal)
        }
        return result
    }

    private fun verbalizeDigit(value: String, altOne: Boolean = false): String {
        val out = buildString {
            for (c in value) append(digitMap[c] ?: c)
        }
        return if (altOne) out.replace("一", "幺") else out
    }

    private fun verbalizeCardinal(valueString: String): String {
        var value = valueString.trimStart('0')
        if (value.isBlank()) return "零"

        val symbols = mutableListOf<String>()
        var idxFromRight = 0
        for (i in value.indices.reversed()) {
            val digit = value[i]
            val mapped = digitMap[digit] ?: continue
            if (digit == '0') {
                if (symbols.firstOrNull() != "零") symbols.add(0, "零")
            } else {
                val unit = units[idxFromRight]
                symbols.add(0, mapped + (unit ?: ""))
            }
            idxFromRight++
        }

        var out = symbols.joinToString("")
            .replace("零零+".toRegex(), "零")
            .replace("零(万|亿|兆)".toRegex(), "$1")
            .replace("(万|亿|兆)零".toRegex(), "$1")
            .trim('零')
        if (out.startsWith("一十")) out = out.removePrefix("一")
        return out.ifBlank { "零" }
    }
}

