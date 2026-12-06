package com.nekospeak.tts.engine.misaki

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EnLexiconReferenceInstrumentedTest {
    private lateinit var lexicon: Lexicon

    @Before
    fun setup() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        lexicon = Lexicon(com.nekospeak.tts.engine.misaki.AndroidG2pResources(context), british = false)
        lexicon.load()
    }

    @Test
    fun testEnLexiconAgainstReferenceGeneratedFixtures() {
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val json = testContext.assets.open("misaki_fixtures/en_lexicon_reference_generated.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val word = obj.getString("word")
            val tag = obj.getString("tag")
            val expected = obj.getString("expected")
            val futureVowel = if (obj.isNull("future_vowel")) null else obj.getBoolean("future_vowel")
            val futureTo = obj.getBoolean("future_to")
            val actual = lexicon.getWord(word, tag, null, TokenContext(futureVowel = futureVowel, futureTo = futureTo)).first
            assertEquals("EN reference fixture '$word'/$tag", expected, actual)
        }
    }
}
