package com.nekospeak.tts.engine.misaki

/**
 * App-side adapter: decomposed-jamo -> IPA.
 *
 * **This is NOT upstream Misaki behaviour.** Upstream `misaki.ko` returns decomposed jamo and
 * every consumer that wants IPA has to transliterate. [KoG2P] therefore keeps the parity-tested
 * jamo output and this object does the transliteration for the synthesis engine, exactly like a
 * downstream `g2pk` caller would.
 *
 * Why the engine needs it: Kokoro-82M v1.0 has no Korean lang code (`a,b,e,f,h,i,j,p,z`) and its
 * phoneme vocab contains no Hangul, so raw jamo would be tokenised to nothing (silence). The
 * mapping below is the same one the previous `KoG2pNative` shim fed the engine (that file is
 * now deleted); it is preserved so
 * wiring [KoG2P] in does not change the acoustic path.
 *
 * The mapping values are jamo-class -> IPA; the tables are the ones previously embedded in
 * `KoG2pNative.kt` (kept verbatim here, combining diacritics included).
 */
object KoJamoIpa {
    private val CHOSEONG =
        mapOf(
            '\u1100' to "k",
            '\u1101' to "k\u0348",
            '\u1102' to "n",
            '\u1103' to "t",
            '\u1104' to "t\u0348",
            '\u1105' to "\u027e",
            '\u1106' to "m",
            '\u1107' to "p",
            '\u1108' to "p\u0348",
            '\u1109' to "s",
            '\u110a' to "s\u0348",
            '\u110b' to "",
            '\u110c' to "t\u0255",
            '\u110d' to "t\u0255\u0348",
            '\u110e' to "t\u0255\u02b0",
            '\u110f' to "k\u02b0",
            '\u1110' to "t\u02b0",
            '\u1111' to "p\u02b0",
            '\u1112' to "h",
        )

    private val JUNGSEONG =
        mapOf(
            '\u1161' to "a",
            '\u1162' to "\u025b",
            '\u1163' to "ja",
            '\u1164' to "j\u025b",
            '\u1165' to "\u028c",
            '\u1166' to "e",
            '\u1167' to "j\u028c",
            '\u1168' to "je",
            '\u1169' to "o",
            '\u116a' to "wa",
            '\u116b' to "w\u025b",
            '\u116c' to "\u00f8",
            '\u116d' to "jo",
            '\u116e' to "u",
            '\u116f' to "w\u028c",
            '\u1170' to "we",
            '\u1171' to "y",
            '\u1172' to "ju",
            '\u1173' to "\u026f",
            '\u1174' to "\u0270i",
            '\u1175' to "i",
        )

    private val JONGSEONG =
        mapOf(
            '\u11a8' to "k\u031a",
            '\u11a9' to "k\u031a",
            '\u11aa' to "k\u031a",
            '\u11ab' to "n",
            '\u11ac' to "n",
            '\u11ad' to "n",
            '\u11ae' to "t\u031a",
            '\u11af' to "l",
            '\u11b0' to "k\u031a",
            '\u11b1' to "m",
            '\u11b2' to "p\u031a",
            '\u11b3' to "l",
            '\u11b4' to "l",
            '\u11b5' to "p\u031a",
            '\u11b6' to "l",
            '\u11b7' to "m",
            '\u11b8' to "p\u031a",
            '\u11b9' to "p\u031a",
            '\u11ba' to "t\u031a",
            '\u11bb' to "t\u031a",
            '\u11bc' to "\u014b",
            '\u11bd' to "t\u031a",
            '\u11be' to "t\u031a",
            '\u11bf' to "k\u031a",
            '\u11c0' to "t\u031a",
            '\u11c1' to "p\u031a",
            '\u11c2' to "t\u031a",
        )

    /**
     * Transliterate a decomposed-jamo string (as returned by [KoG2P.phonemize]) into IPA.
     * Onset+vowel(+coda) runs become one IPA syllable; anything else is copied through.
     */
    fun transliterate(jamo: String): String {
        val out = StringBuilder(jamo.length)
        var i = 0
        while (i < jamo.length) {
            val c = jamo[i]
            val next = jamo.getOrNull(i + 1)
            when {
                CHOSEONG.containsKey(c) && next != null && JUNGSEONG.containsKey(next) -> {
                    out.append(CHOSEONG.getValue(c)).append(JUNGSEONG.getValue(next))
                    var k = i + 2
                    val coda = jamo.getOrNull(k)
                    if (coda != null && JONGSEONG.containsKey(coda)) {
                        out.append(JONGSEONG.getValue(coda))
                        k++
                    }
                    i = k
                }

                JUNGSEONG.containsKey(c) -> {
                    out.append(JUNGSEONG.getValue(c))
                    i++
                }

                JONGSEONG.containsKey(c) -> {
                    out.append(JONGSEONG.getValue(c))
                    i++
                }

                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }
}
