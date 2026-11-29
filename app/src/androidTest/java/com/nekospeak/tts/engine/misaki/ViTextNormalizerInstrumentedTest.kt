package com.nekospeak.tts.engine.misaki

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.json.JSONArray
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ViTextNormalizerInstrumentedTest {
    private lateinit var normalizer: ViTextNormalizer

    @Before
    fun setup() {
        normalizer = ViTextNormalizer(AndroidG2pResources(InstrumentationRegistry.getInstrumentation().targetContext))
        normalizer.load()
    }

    @Test
    fun testCleanerGoldenFixtures() {
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val json = testContext.assets.open("misaki_fixtures/vi_cleaner_reference_generated.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val input = obj.getString("input")
            val expected = obj.getString("expected")
            val actual = normalizer.normalize(input)
            assertEquals("VI cleaner reference fixture '$input'", expected, actual)
        }
    }
}
