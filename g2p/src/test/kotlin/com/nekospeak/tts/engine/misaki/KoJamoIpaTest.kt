package com.nekospeak.tts.engine.misaki

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Tests for the app-side jamo -> IPA adapter [KoJamoIpa].
 *
 * This is NOT a parity test: upstream `misaki.ko` emits decomposed jamo and has no IPA step.
 * [KoJamoIpa] exists so the synthesis engine (whose Kokoro vocab has no Hangul) keeps working.
 * The inputs here are [KoG2P.phonemize] outputs, so this also guards the wiring
 * `KoJamoIpa.transliterate(KoG2P().phonemize(text))`.
 */
class KoJamoIpaTest {
    private lateinit var g2p: KoG2P

    private fun locateAsset(relative: String): File? =
        listOf("src/main/assets/$relative", "app/src/main/assets/$relative")
            .map { File(it) }
            .firstOrNull { it.exists() }

    @Before
    fun setUp() {
        val idioms = locateAsset("misaki/g2pkc/idioms.txt")
        val cmu = locateAsset("misaki/g2pkc/cmudict.tsv")
        assumeTrue("g2pkc assets missing", idioms != null && cmu != null)
        g2p = KoG2P()
        g2p.loadIdioms(idioms!!.readLines().asSequence())
        g2p.loadCmu(cmu!!.readLines().asSequence())
    }

    @Test
    fun transliteratesJamoToIpa() {
        val cases =
            listOf(
                "안녕하세요." to "annj\u028c\u014bhasejo.",
                "학교" to "hak\u031ak\u0348jo",
                "한국어를 공부합니다." to "hankuk\u028c\u027e\u026fl ko\u014bpuhamnita.",
                "값" to "kap\u031a",
                "꽃" to "k\u0348ot\u031a",
                "앉다" to "ant\u0348a",
                "3개" to "sek\u025b",
                "가" to "ka",
                "각" to "kak\u031a",
            )
        for ((text, expected) in cases) {
            assertEquals("jamo->IPA '$text'", expected, KoJamoIpa.transliterate(g2p.phonemize(text)))
        }
    }
}
