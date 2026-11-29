package com.nekospeak.tts.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import com.nekospeak.tts.engine.misaki.KoJamoIpa

/** Survey, not a claim of uniform upstream parity: some source oracles disable OOV fallbacks. */
class MisakiCorpusSurveyTest {
    private companion object {
        // These specific upstream fixtures disable embedded English; the app enables it.
        val VI_FOREIGN_TOKEN_CASES = setOf("F.C.", "NVIDIA", "LLC", "sars-cov", "a-b_c", "Neko[/nɛko/]", "hello world", "python", "dr. nguyễn", "5in")
        val JA_PUNCTUATION_CASES = setOf("テスト！", "テスト？", "（テスト）", "テスト・テスト", "、。！？")
    }
    @Test fun compareEveryReferenceRow() {
        val inst = InstrumentationRegistry.getInstrumentation()
        // The independent VI corpus fixes the northern dialect; never write user preferences.
        val settings = object : com.nekospeak.tts.data.EngineSettings by com.nekospeak.tts.data.engineSettings(inst.targetContext) {
            override val vietnameseDialect = "north"
        }
        val frontend = Phonemizer(inst.targetContext, settings)
        runBlocking { frontend.load() }
        val rows = inst.context.assets.open("misaki_fixtures/corpus-survey.json").bufferedReader().use {
            JsonParser.parseReader(it).asJsonArray
        }
        val file = File(inst.targetContext.getExternalFilesDir(null), "misaki-survey.jsonl")
        val failures = mutableListOf<String>()
        var gated = 0
        file.bufferedWriter().use { out ->
            for ((index, row) in rows.withIndex()) {
                val (lang, suite, text, oracle) = row.asJsonArray.map { it.asString }
                val expected = if (suite == "ko_adapted") KoJamoIpa.transliterate(oracle) else oracle
                val actual = frontend.phonemize(text, lang)
                val ids = frontend.tokenize(actual)
                // Gate only comparable strata. The survey still records every other case,
                // including eSpeak version differences and corpora generated without OOV.
                val strict = when (suite) {
                    "en", "en_punct", "zh", "espeak_es", "espeak_fr-fr", "espeak_pt-br", "espeak_hi" -> true
                    "espeak_it" -> text == "Ciao, come stai?"
                    "ko_adapted" -> text.none { it.isLetter() && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.HANGUL }
                    "he" -> text.any { it.code in 0x05B0..0x05C7 } && text.none { it in 'a'..'z' || it in 'A'..'Z' }
                    "vi" -> text !in VI_FOREIGN_TOKEN_CASES
                    "ja_derivable" -> text in JA_PUNCTUATION_CASES
                    else -> false
                }
                if (strict) {
                    gated++
                    if (expected != actual) failures += "$suite: $text expected <$expected> got <$actual>"
                }
                out.appendLine(JSONArray(listOf(index, suite, text, expected, actual, ids)).toString())
            }
        }
        assertEquals(2695, gated)
        assertEquals(3173, rows.size())
        assertEquals(rows.size(), file.useLines { it.count() })
        org.junit.Assert.assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun dialectChangeIsVisibleWithoutRecreatingTheFrontend() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = object : com.nekospeak.tts.data.EngineSettings by com.nekospeak.tts.data.engineSettings(context) {
            override var vietnameseDialect = "north"
        }
        val frontend = Phonemizer(context, settings)
        runBlocking { frontend.load() }
        val text = "tiêm"
        val north = frontend.phonemize(text, "vi")
        settings.vietnameseDialect = "south"
        val south = frontend.phonemize(text, "vi")
        org.junit.Assert.assertNotEquals("southern monophthong before final m", north, south)
        assertEquals(Phonemizer(context, settings).phonemize(text, "vi"), south)
        settings.vietnameseDialect = "north"
        assertEquals(north, frontend.phonemize(text, "vi"))
    }

    @Test fun measureFrontendQueries() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val start = System.nanoTime()
        val frontend = Phonemizer(inst.targetContext)
        runBlocking { frontend.load() }
        val report = JSONObject().put("loadUs", (System.nanoTime()-start)/1000)
        val queries = listOf("I read the book yesterday.", "Please record the record.", "He will read it again.", "I object to that object.", "The wind will wind the clock.", "I live in London.")
        for (lang in listOf("en-us", "en-gb")) {
            val times = JSONArray()
            for (text in listOf(queries.first()) + List(5) { queries.first() } + queries.drop(1)) {
                val tick = System.nanoTime()
                val phones = frontend.phonemize(text, lang)
                val ids = frontend.tokenize(phones)
                val elapsed = (System.nanoTime() - tick) / 1000
                check(ids.isNotEmpty())
                times.put(elapsed)
            }
            report.put(lang, times)
        }
        val chinese = JSONArray()
        for (query in listOf("银行", "我去银行取钱。", "行长")) {
            val tick = System.nanoTime()
            check(frontend.tokenize(frontend.phonemize(query, "zh")).isNotEmpty())
            chinese.put((System.nanoTime()-tick)/1000)
        }
        report.put("zh", chinese)
        File(inst.targetContext.getExternalFilesDir(null), "misaki-query-times.json").writeText(report.toString())
    }
}
