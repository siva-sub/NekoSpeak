package com.nekospeak.tts.engine.misaki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Parity for the Chinese port against upstream `misaki.zh` executed by the live oracle
 * (`scripts/g2p/gen_zh_fixtures.py`, misaki @ fba12365 + real pypinyin/jieba/cn2an).
 *
 * The port must reproduce `ZHG2P.legacy_call`, which is the path Kokoro-82M takes:
 * `KPipeline` passes `version=None` unless the repo id ends in `/Kokoro-82M`, and the
 * app ships Kokoro-82M, so the `'1.1'` `ZHFrontend` is NOT used.
 *
 * Highest-value assertions are the polyphonic words: the previous character-by-character
 * lookup read 银行 as `yin2 xing2` instead of `yin2 hang2`.
 */
class ZhG2PParityTest {
    private data class Syllable(
        val pinyin: String,
        val ipa: String,
    )

    private data class Sentence(
        val text: String,
        val phonemes: String,
    )

    /** Upstream `ZHG2P.py2ipa` for individual tone-3 syllables. */
    private val syllables =
        listOf(
            Syllable("yin2", "i\u2197n"),
            Syllable("hang2", "xa\u2197\u014B"),
            Syllable("xing2", "\u0255i\u2197\u014B"),
            Syllable("zhang3", "\uAB67a\u2193\u014B"),
            Syllable("lie4", "lje\u2198"),
            Syllable("ni3", "ni\u2193"),
            Syllable("hao3", "xau\u032F\u2193"),
            Syllable("shi4", "\u0282\u0268\u2198"),
            Syllable("jie4", "\u02A8je\u2198"),
            Syllable("zhong1", "\uAB67\u028A\u2192\u014B"),
            Syllable("guo2", "kwo\u2197"),
            Syllable("bei3", "pei\u032F\u2193"),
            Syllable("jing1", "\u02A8i\u2192\u014B"),
            Syllable("wu3", "u\u2193"),
            Syllable("er4", "\u025A\u2198"),
            Syllable("san1", "sa\u2192n"),
            Syllable("wu3", "u\u2193"),
            Syllable("ling2", "li\u2197\u014B"),
            Syllable("de5", "t\u0264"),
        )

    /** Upstream `ZHG2P(text)` for whole sentences (jieba word segmentation included). */
    private val sentences =
        listOf(
            Sentence("\u94F6\u884C", "i\u2197nxa\u2197\u014B"),
            Sentence("\u884C\u5217", "xa\u2197\u014Blje\u2198"),
            Sentence("\u884C\u957F", "xa\u2197\u014B\uAB67a\u2193\u014B"),
            Sentence("\u884C\u4EBA", "\u0255i\u2197\u014B\u027B\u0259\u2197n"),
            Sentence(
                "\u6211\u53BB\u94F6\u884C\u53D6\u94B1\u3002",
                "wo\u2193 \u02A8\u02B0y\u2198 i\u2197nxa\u2197\u014B \u02A8\u02B0y\u2193 \u02A8\u02B0j\u025B\u2197n.",
            ),
            Sentence(
                "\u4ECA\u5929\u5929\u6C14\u5F88\u597D\u3002",
                "\u02A8i\u2192nt\u02B0j\u025B\u2192nt\u02B0j\u025B\u2192n\u02A8\u02B0i\u2198 x\u0259\u2193n xau\u2193.",
            ),
            Sentence(
                "\u4ED6\u662F\u4E00\u4E5D\u516B\u96F6\u5E74\u51FA\u751F\u7684\u3002",
                "t\u02B0a\u2192 \u0282\u0268\u2198 i\u2192\u02A8jou\u2193pa\u2192 li\u2197\u014Bnj\u025B\u2197n \uAB67\u02B0u\u2192\u0282\u0259\u2192\u014B t\u0264.",
            ),
            Sentence("\u4F60\u597D\uFF0C\u4E16\u754C\uFF01", "ni\u2193xau\u2193, \u0282\u0268\u2198\u02A8je\u2198!"),
            Sentence(
                "\u5317\u4EAC\u662F\u4E2D\u56FD\u7684\u9996\u90FD\u3002",
                "pei\u2193\u02A8i\u2192\u014B \u0282\u0268\u2198 \uAB67\u028A\u2192\u014Bkwo\u2197 t\u0264 \u0282ou\u2193tu\u2192.",
            ),
            Sentence(
                "\u4E00\u5171\u6709\u4E09\u70B9\u4E94\u516C\u65A4\u3002",
                "i\u2192k\u028A\u2198\u014B jou\u2193 sa\u2192ntj\u025B\u2193n u\u2193k\u028A\u2192\u014B\u02A8i\u2192n.",
            ),
        )

    /** Sentences whose segmentation depends on jieba's not-yet-ported `finalseg` HMM. */
    private val KNOWN_DIVERGENT = setOf("\u4ED6\u662F\u4E00\u4E5D\u516B\u96F6\u5E74\u51FA\u751F\u7684\u3002")

    private lateinit var g2p: ZhG2P
    private var segmenterLoaded = false

    private fun locateAsset(relative: String): File? =
        listOf("src/main/assets/$relative", "app/src/main/assets/$relative")
            .map { File(it) }
            .firstOrNull { it.exists() }

    @Before
    fun setUp() {
        g2p = ZhG2P()
        val pinyin = locateAsset("misaki/zh/pinyin_dict.txt")
        val phrases = locateAsset("misaki/zh/phrases_dict.txt")
        assumeTrue(
            "generated zh assets missing - run scripts/g2p/gen_zh_assets.py",
            pinyin != null && phrases != null,
        )
        locateAsset("misaki/zh/pinyin_syllables.txt")?.let { syl ->
            Transcription.loadSyllables(syl.readLines().asSequence())
            assertEquals("syllable table", 426, Transcription.syllableCount())
        }
        g2p.loadCharacters(pinyin!!.readLines().asSequence())
        g2p.loadPhrases(phrases!!.readLines().asSequence())

        locateAsset("misaki/zh/jieba_dict.txt")?.let { dict ->
            val seg = JiebaSegmenter()
            seg.loadFromFile(dict)
            // jieba's second stage: without this, runs of single-character words are cut
            // differently from Python jieba.
            locateAsset("misaki/zh/finalseg_emit.txt")?.let { emit ->
                seg.loadFinalseg(emit.readLines().asSequence())
                assertEquals("finalseg emit entries", 35224, seg.emitEntryCount())
            }
            g2p.useSegmenter(seg)
            segmenterLoaded = true
        }
    }

    @Test
    fun tablesAreTheFullUpstreamDictionaries() {
        // Upstream: 41,923 character readings and 47,111 phrase overrides.
        assertEquals(41923, g2p.characterReadingCount())
        assertEquals(47111, g2p.phraseCount())
    }

    @Test
    fun syllableTranscriptionMatchesUpstream() {
        syllables.forEach { s ->
            assertEquals("py2ipa('${s.pinyin}')", s.ipa, g2p.py2ipa(s.pinyin))
        }
    }

    @Test
    fun polyphonicWordsUseThePhraseDictionary() {
        // The whole point of shipping phrases_dict: 行 is xing2 alone but hang2 in 银行.
        assertEquals("i\u2197nxa\u2197\u014B", g2p.word2ipa("\u94F6\u884C")) // 银行 yin2 hang2
        assertTrue(g2p.word2ipa("\u94F6\u884C") != "i\u2197n\u0255i\u2197\u014B") // not xing2
    }

    @Test
    fun sentencePhonemesMatchUpstream() {
        assumeTrue("jieba dictionary not loaded", segmenterLoaded)
        sentences.forEach { s ->
            assertEquals("legacyCall('${s.text}')", s.phonemes, g2p.phonemize(s.text))
        }
    }

    /**
     * The finalseg HMM stage must actually be loaded, otherwise `__cut_DAG` silently
     * degrades to character-by-character output for unknown runs (which is how
     * 一九八零 previously lost its 九).
     */
    @Test
    fun finalsegTablesAreLoaded() {
        assumeTrue("jieba dictionary not loaded", segmenterLoaded)
        val seg = JiebaSegmenter()
        locateAsset("misaki/zh/jieba_dict.txt")!!.let { seg.loadFromFile(it) }
        val emit = locateAsset("misaki/zh/finalseg_emit.txt")
        assumeTrue("finalseg emit asset missing", emit != null)
        seg.loadFinalseg(emit!!.readLines().asSequence())
        assertEquals(35224, seg.emitEntryCount())
    }
}
