package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/** End-to-end through the same load, normalization, language routing and vocabulary as Kokoro. */
class MisakiShippingAuditTest {
    @Test fun realFrontendMatchesPinnedSentenceOracles() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val frontend = Phonemizer(instrumentation.targetContext)
        runBlocking { frontend.load() }
        val cases = instrumentation.context.assets.open("misaki_fixtures/shipping_audit.json").bufferedReader().use {
            JsonParser.parseReader(it).asJsonObject.getAsJsonArray("cases")
        }
        val failures = mutableListOf<String>()
        for (row in cases) {
            val obj = row.asJsonObject
            val lang = obj["lang"].asString
            val text = obj["text"].asString
            val expected = obj["phones"].asString
            val actual = frontend.phonemize(text, lang)
            if (actual != expected || frontend.tokenize(actual).isEmpty()) {
                failures += "$lang | $text | expected <$expected> | got <$actual>"
            }
        }
        assertTrue("${failures.size}/${cases.size()} mismatches:\n${failures.joinToString("\n")}", failures.isEmpty())
    }
}
