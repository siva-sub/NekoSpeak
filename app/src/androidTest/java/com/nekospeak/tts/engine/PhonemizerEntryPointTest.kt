package com.nekospeak.tts.engine

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Value assertions through the shipping entry point, including its production load sequence. */
@RunWith(AndroidJUnit4::class)
class PhonemizerEntryPointTest {
    private fun phonemizer() =
        Phonemizer(ApplicationProvider.getApplicationContext<Context>()).also {
            // KokoroEngine.initialize() does this before phonemize(). Without it a fresh
            // install has neither eSpeak's data nor the Chinese frontend tables.
            runBlocking { it.load() }
        }

    private fun fixtures(name: String) =
        InstrumentationRegistry
            .getInstrumentation()
            .context.assets
            .open("misaki_fixtures/$name")
            .bufferedReader()
            .use { JsonParser.parseString(it.readText()).asJsonObject }

    private fun assertLanguage(language: String) {
        val entry =
            fixtures("entry_point_fixtures.json")
                .getAsJsonArray("cases")
                .single { it.asJsonObject.get("language").asString == language }
                .asJsonObject
        val text = entry.get("text").asString
        val phonemizer = phonemizer()
        val actual = phonemizer.phonemize(text, language)
        Log.i("PhonemizerEntryPoint", "$language input='$text' output='$actual'")
        assertEquals("$language / $text", entry.get("phonemes").asString, actual)
        assertTrue("$language must yield model tokens", phonemizer.tokenize(actual).isNotEmpty())
    }

    @Test
    fun hindiMatchesUpstream() = assertLanguage("hi")

    @Test
    fun arabicMatchesUpstream() = assertLanguage("ar")

    @Test
    fun russianMatchesUpstream() = assertLanguage("ru")

    @Test
    fun greekMatchesUpstream() = assertLanguage("el")

    @Test
    fun spanishMatchesUpstream() = assertLanguage("es")

    @Test
    fun chineseHanMatchesUpstream() = assertLanguage("zh")

    @Test
    fun japaneseLabelFallbackSelectsCurrentPhone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val wrapper = OpenJtalkWrapper()
        assertTrue(wrapper.initializeSafe(context))
        // 世界 has s/e/k/a/i as current phones. The old parser took prevprev
        // instead, yielding xxxxsilseka and losing the final vowel.
        assertEquals("sekai", wrapper.textToKana("世界", kana = false))
        // The label fallback must NOT coincide with the cutlet bridge for 新聞 (OpenJTalk
        // phone inventory vs misaki cutlet IPA). That difference is what lets the
        // cold-first-call probe below detect the readiness bug; 世界 matches on both paths.
        assertNotEquals(
            "label fallback must differ from the bridge for 新聞",
            "\u0255imb\u028f\u0272",
            wrapper.textToKana("新聞", kana = false),
        )
    }

    /**
     * Round-2 P1 regression: text2mecab() writes unbounded output, and the JNI wrapper
     * gave it a fixed 1024-byte stack buffer. 600 kana characters are 1800 UTF-8 bytes,
     * which overflowed the stack as soon as the Japanese route started calling native
     * code on every first utterance. Covers both JNI sites (textToKana and g2p).
     */
    @Test
    fun longKanaInputDoesNotOverflowNativeTextBuffer() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val longText = "\u3042".repeat(600)

        val out = phonemizer().phonemize(longText, "ja")
        assertTrue("long kana must phonemize, not crash", out.isNotBlank())

        val wrapper = OpenJtalkWrapper()
        assertTrue(wrapper.initializeSafe(context))
        assertTrue("g2p must return labels for long input", wrapper.g2p(longText).isNotEmpty())
    }

    /** Run this method alone as well: a prior bridge test must not hide a cold-start bug. */
    @Test
    fun japaneseHanMatchesUpstreamOnFirstCall() {
        val phonemizer = phonemizer()
        val cases = fixtures("ja_kanji_bridge_fixtures.json").getAsJsonArray("cases")
        // 新聞 runs FIRST as the cold-first-call probe: its bridge value (cutlet IPA) cannot
        // come from the OpenJTalk label fallback (different phone inventory), so restoring
        // the readiness bug makes this test fail. 世界 matches on both paths and would pass.
        val ordered = cases.sortedBy { if (it.asJsonObject.get("input").asString == "新聞") 0 else 1 }
        for (element in ordered) {
            val entry = element.asJsonObject
            val text = entry.get("input").asString
            val actual = phonemizer.phonemize(text, "ja")
            Log.i("PhonemizerEntryPoint", "ja input='$text' output='$actual'")
            assertEquals("ja / $text", entry.get("phonemes").asString, actual)
            assertTrue("ja must yield model tokens", phonemizer.tokenize(actual).isNotEmpty())
        }
    }
}
