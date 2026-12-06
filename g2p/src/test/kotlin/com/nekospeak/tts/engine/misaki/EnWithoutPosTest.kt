package com.nekospeak.tts.engine.misaki

import com.google.gson.JsonParser
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileNotFoundException

class EnWithoutPosTest {
    @get:Rule val privateStorage = TemporaryFolder()

    @Test
    fun missingModelFallsBackToGuessTagWithoutFailing() {
        val resources = object : G2pResources {
            override val filesDir = privateStorage.root
            override fun open(path: String): java.io.InputStream = throw FileNotFoundException(path)
        }
        val tagger = PosTagger.create(resources)
        assertNull(tagger)
        val dictionaries = File("src/main/assets/misaki/data")
        val lexicon = Lexicon(null, british = false)
        lexicon.loadFromFiles(File(dictionaries, "us_gold.json"), File(dictionaries, "us_silver.json"))
        val g2p = G2P(lexicon, fallback = null, unk = "", posTagger = tagger)

        val fixtures = checkNotNull(javaClass.getResourceAsStream("/g2p/en_fixtures.json")).bufferedReader().use {
            JsonParser.parseReader(it).asJsonArray
        }
        val output = fixtures.associate { fixture ->
            val sentence = fixture.asJsonObject["text"].asString
            sentence to g2p.phonemize(sentence, OutputMode.KOKORO)
        }
        assertTrue(output.size == 29 && output.values.all { it.isNotBlank() })
        // The heuristic cannot disambiguate both readings of “record”.
        assertFalse(output.getValue("Please record the record.") == "plˈiz ɹəkˈɔɹd ðə ɹˈɛkəɹd.")
    }
}
