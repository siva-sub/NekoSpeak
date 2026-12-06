package com.nekospeak.tts.engine.misaki

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class JiebaSegmenterTest {
    @get:org.junit.Rule val temp = org.junit.rules.TemporaryFolder()

    @Test fun bundledDictionaryDoesNotPublishAPartialCopyAndExistingOverrideStillWins() {
        val directory = temp.newFolder()
        var dictionaryReads = 0
        val resources = object : G2pResources {
            override val filesDir = directory
            override fun open(path: String): java.io.InputStream = when (path) {
                "misaki/zh/jieba_dict.txt" -> {
                    dictionaryReads++
                    "苹果树 100 n\n".byteInputStream()
                }
                else -> "".byteInputStream()
            }
        }
        val installed = File(directory, "jieba_dict.txt")
        val bundled = JiebaSegmenter().apply { loadTables(resources) }
        assertEquals(listOf("苹果树"), bundled.segment("苹果树"))
        assertFalse(installed.exists())
        installed.writeText("山茶花 100 n\n".repeat(100))
        val override = JiebaSegmenter().apply { loadTables(resources) }
        assertEquals(listOf("山茶花"), override.segment("山茶花"))
        assertEquals(1, dictionaryReads)
    }

    // Test: "我喜欢中文" → ["我", "喜欢", "中文"]
    @Test
    fun basicSegmentation() {
        val segmenter = JiebaSegmenter()
        segmenter.loadBuiltin()
        val result = segmenter.segment("我喜欢中文")
        assertEquals(listOf("我", "喜欢", "中文"), result)
    }

    // Test: "中华人民共和国" → ["中华人民共和国"] (single word in dict)
    @Test
    fun singleDictWord() {
        val segmenter = JiebaSegmenter()
        segmenter.loadBuiltin()
        val result = segmenter.segment("中华人民共和国")
        assertEquals(listOf("中华人民共和国"), result)
    }

    // Test: "北京天安门" → ["北京", "天安门"]
    @Test
    fun multiWordSegmentation() {
        val segmenter = JiebaSegmenter()
        segmenter.loadBuiltin()
        val result = segmenter.segment("北京天安门")
        assertEquals(listOf("北京", "天安门"), result)
    }

    // Test: Unknown word falls back to single characters
    @Test
    fun unknownWordFallback() {
        // Values pinned from upstream jieba:
        //   jieba.lcut('希格斯')       == ['希', '格斯']       (格斯 IS a dictionary word)
        //   jieba.lcut('希格斯玻色子') == ['希', '格斯', '玻色子']
        //   jieba.lcut('我去银行取钱') == ['我', '去', '银行', '取', '钱']
        // The previous expectation ['希','格','斯'] was invented, not upstream behaviour.
        val dict = locate("misaki/zh/jieba_dict.txt")
        assumeTrue("jieba dictionary asset missing - run scripts/g2p/gen_zh_assets.py", dict != null)
        val segmenter = JiebaSegmenter()
        segmenter.loadFromFile(dict!!)
        locate("misaki/zh/finalseg_emit.txt")?.let { segmenter.loadFinalseg(it.readLines().asSequence()) }

        assertEquals(listOf("希", "格斯"), segmenter.segment("希格斯"))
        assertEquals(listOf("希", "格斯", "玻色子"), segmenter.segment("希格斯玻色子"))
        assertEquals(listOf("我", "去", "银行", "取", "钱"), segmenter.segment("我去银行取钱"))
    }

    private fun locate(relative: String): java.io.File? =
        listOf("src/main/assets/$relative", "app/src/main/assets/$relative")
            .map { java.io.File(it) }
            .firstOrNull { it.exists() }

    // Test: DAG construction produces correct edges
    @Test
    fun dagConstruction() {
        val segmenter = JiebaSegmenter()
        segmenter.loadBuiltin()
        val text = "我喜欢"
        val dag = segmenter.buildDAG(text)

        // Position 0 ("我"): should have edge to 1
        assertTrue("Position 0 should have edges", dag.containsKey(0))
        assertTrue("Position 0 should connect to position 1", dag[0]!!.contains(1))

        // Position 1 ("喜"): should have edge to 2 (single char) and 3 (喜欢 is in dict)
        assertTrue("Position 1 should have edges", dag.containsKey(1))
        assertTrue("Position 1 should connect to position 2 (single char)", dag[1]!!.contains(2))
        assertTrue("Position 1 should connect to position 3 (喜欢)", dag[1]!!.contains(3))
    }

    // Test: DP route calculation maximizes word weights
    @Test
    fun dpRouteCalculation() {
        val segmenter = JiebaSegmenter()
        segmenter.loadBuiltin()
        val text = "我喜欢中文"
        val result = segmenter.segment(text)

        // Should prefer longer known words over single characters
        // "喜欢" and "中文" should be single segments, not "喜" "欢" "中" "文"
        assertTrue(
            "Should not fragment known words",
            result.contains("喜欢") && result.contains("中文"),
        )
    }

    // Test: Empty input
    @Test
    fun emptyInput() {
        val segmenter = JiebaSegmenter()
        segmenter.loadBuiltin()
        val result = segmenter.segment("")
        assertEquals(emptyList<String>(), result)
    }

    // Test: Single character
    @Test
    fun singleChar() {
        val segmenter = JiebaSegmenter()
        segmenter.loadBuiltin()
        val result = segmenter.segment("我")
        assertEquals(listOf("我"), result)
    }
}
