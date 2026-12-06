package com.nekospeak.tts.engine.kitten

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Test-first specs for [KittenSupport] — the KittenTTS v0.8 text frontend.
 *
 * Ground truth: upstream `KittenML/KittenTTS` `kittentts/onnx_model.py`
 * (`TextCleaner`, `basic_english_tokenize`, `_prepare_inputs`) and
 * `KittenML/kitten-tts-nano-0.8-int8` `config.json`. Expected token IDs were
 * produced by running the upstream Python class and capturing its dictionary.
 */
class KittenSupportTest {
    // ---- TextCleaner char table (verbatim-port regression pins) ----

    @Test
    fun charTableMatchesUpstreamIds() {
        // IDs captured from upstream TextCleaner.word_index_dictionary.
        assertEquals(0, KittenSupport.charToId['$'])
        assertEquals(1, KittenSupport.charToId[';'])
        assertEquals(16, KittenSupport.charToId[' '])
        assertEquals(17, KittenSupport.charToId['A'])
        assertEquals(42, KittenSupport.charToId['Z'])
        assertEquals(43, KittenSupport.charToId['a'])
        assertEquals(68, KittenSupport.charToId['z'])
        assertEquals(69, KittenSupport.charToId['ɑ'])
        assertEquals(156, KittenSupport.charToId['ˈ'])
        assertEquals(157, KittenSupport.charToId['ˌ'])
        assertEquals(177, KittenSupport.charToId['ᵻ'])
        // The wrap "end token" id 10 is the ellipsis slot in the upstream table.
        assertEquals(10, KittenSupport.charToId['…'])
    }

    @Test
    fun duplicateSymbolsUseLastIndexLikePython() {
        // Python builds dicts[symbols[i]] = i in a loop → LAST occurrence wins.
        // '"' appears 3× in the punctuation block (last at abs index 15).
        assertEquals(15, KittenSupport.charToId['"'])
    }

    @Test
    fun unknownCharsAreDroppedNotCrashed() {
        // TextCleaner.__call__ swallows KeyError → unknown chars vanish.
        assertEquals(emptyList<Int>(), KittenSupport.encode("☃"))
        assertEquals(listOf(43), KittenSupport.encode("a☃"))
    }

    // ---- basic_english_tokenize ----

    @Test
    fun basicTokenizeSplitsWordsAndPunctuation() {
        // re.findall(r"\w+|[^\w\s]", x) then ' '.join(...)
        assertEquals("hello , world", KittenSupport.basicEnglishTokenize("hello, world"))
        // Python \w is Unicode: IPA words stay whole (Java ASCII \w would split).
        assertEquals("həˈloʊ", KittenSupport.basicEnglishTokenize("həˈloʊ"))
        assertEquals("həˈloʊ wɜːld", KittenSupport.basicEnglishTokenize("həˈloʊ  wɜːld"))
    }

    // ---- Token wrap ----

    @Test
    fun tokensWrapWithStartAndEnd() {
        // upstream: tokens.insert(0, 0); tokens.append(10); tokens.append(0)
        assertEquals(listOf(0, 43, 10, 0), KittenSupport.wrap(listOf(43)))
        assertEquals(listOf(0, 10, 0), KittenSupport.wrap(emptyList()))
    }

    @Test
    fun fullPipelineMatchesUpstreamShape() {
        // phoneme string → tokenize → join → encode → wrap
        // 'h' = LETTERS index 7 → abs id 50 (ground-truthed against upstream TextCleaner)
        val ids = KittenSupport.tokensFromPhonemes("h")
        assertEquals(listOf(0, 50, 10, 0), ids)
    }

    // ---- Style row selection (ref_id = min(len(text), N-1)) ----

    @Test
    fun styleRowClampsToVoiceRowCount() {
        assertEquals(0, KittenSupport.styleRowFor(textLen = 0, numVectors = 1))
        assertEquals(7, KittenSupport.styleRowFor(textLen = 7, numVectors = 400))
        assertEquals(399, KittenSupport.styleRowFor(textLen = 5000, numVectors = 400))
    }

    // ---- config.json (speed priors + aliases) ----

    @Test
    fun parsesRealV08Config() {
        val json =
            """
            {
              "name": "Kitten TTS Nano",
              "version": "0.8",
              "model_file": "kitten_tts_nano_v0_8.onnx",
              "speed_priors": {"expr-voice-2-f": 0.8, "expr-voice-4-m": 0.9},
              "voice_aliases": {"Bella": "expr-voice-2-f", "Leo": "expr-voice-5-m"}
            }
            """.trimIndent()
        val cfg = KittenSupport.parseConfig(json)
        assertEquals("kitten_tts_nano_v0_8.onnx", cfg?.modelFile)
        assertEquals(0.8f, cfg?.speedPriors?.get("expr-voice-2-f") ?: 0f, 1e-6f)
        assertEquals("expr-voice-2-f", cfg?.resolveVoice("Bella"))
        assertEquals("expr-voice-5-m", cfg?.resolveVoice("Leo"))
        // Unaliased names pass through untouched.
        assertEquals("expr-voice-3-f", cfg?.resolveVoice("expr-voice-3-f"))
    }

    @Test
    fun speedPriorAppliesOnlyToKnownVoices() {
        val cfg =
            KittenSupport.KittenConfig(
                speedPriors = mapOf("expr-voice-2-f" to 0.8f),
                voiceAliases = emptyMap(),
            )
        assertEquals(0.8f, cfg.applySpeedPrior("expr-voice-2-f", 1.0f), 1e-6f)
        assertEquals(1.5f, cfg.applySpeedPrior("unknown", 1.5f), 1e-6f)
    }

    @Test
    fun missingConfigIsHarmless() {
        // No config ⇒ aliases resolve to themselves and speed passes through.
        assertEquals("Bella", KittenSupport.KittenConfig.EMPTY.resolveVoice("Bella"))
        assertEquals(1f, KittenSupport.KittenConfig.EMPTY.applySpeedPrior("x", 1f), 1e-6f)
    }
}
