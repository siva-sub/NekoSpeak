package com.nekospeak.tts.engine.misaki

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.json.JSONArray
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZhTextNormalizerInstrumentedTest {
    private lateinit var normalizer: ZhTextNormalizer

    @Before
    fun setup() {
        normalizer = ZhTextNormalizer(com.nekospeak.tts.engine.misaki.traditionalToSimplified())
    }

    @Test
    fun testZhNormalizationGoldenCorpus() {
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val json = testContext.assets.open("misaki_fixtures/zh_normalization_reference_generated.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val input = obj.getString("input")
            val expected = obj.getString("expected")
            val actual = normalizer.normalize(input)
            assertEquals("ZH normalize reference fixture '$input'", expected, actual)
        }
    }
}
