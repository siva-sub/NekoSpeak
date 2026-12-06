package com.nekospeak.tts.engine.kitten

import com.google.gson.Gson
import com.google.gson.JsonObject

/**
 * KittenTTS v0.8 text frontend + voice-config support.
 *
 * Faithful port of upstream `KittenML/KittenTTS` `kittentts/onnx_model.py`:
 *  - [encode] / [charToId]: `TextCleaner` char table, built verbatim from the
 *    upstream symbol blocks (`_pad` + `_punctuation` + `_letters` + `_letters_ipa`).
 *    Duplicate symbols keep the LAST index, exactly like the upstream Python
 *    dict comprehension `dicts[symbols[i]] = i`.
 *  - [basicEnglishTokenize]: upstream `basic_english_tokenize` —
 *    `re.findall(r"\w+|[^\w\s]", text)` joined with single spaces.
 *  - [wrap]: upstream token framing — `insert(0, 0)` … `append(10)`, `append(0)`.
 *  - [styleRowFor]: upstream style lookup `ref_id = min(len(text), shape[0] - 1)`.
 *
 * IMPORTANT — phonemizer inventory: KittenTTS is trained on RAW eSpeak-ng
 * phonemes (`EspeakBackend("en-us", preserve_punctuation=True, with_stress=True)`,
 * no tie characters, no misaki mapping). Feed [tokensFromPhonemes] with raw
 * eSpeak output only — NOT misaki IPA and NOT `EspeakG2pMapping` output.
 */
internal object KittenSupport {
    /** Upstream `tokens.insert(0, 0)` — `$` pad slot. */
    const val PAD_TOKEN_ID = 0

    /** Upstream `tokens.append(10)` — end-of-input slot (`…` row of the table). */
    const val END_TOKEN_ID = 10

    // ---- Verbatim symbol blocks from kittentts/onnx_model.py `TextCleaner` ----
    private const val PAD = "$"
    private const val PUNCTUATION = ";:,.!?¡¿—…\"«»\"\" "
    private const val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private const val LETTERS_IPA =
        "ɑɐɒæɓʙβɔɕçɗɖðʤəɘɚɛɜɝɞɟʄɡɠɢʛɦɧħɥʜɨɪʝɭɬɫɮʟɱɯɰŋɳɲɴøɵɸθœɶʘɹɺɾɻʀʁɽʂʃʈʧʉʊʋⱱʌɣɤʍχʎʏʑʐʒʔʡʕʢǀǁǂǃˈˌːˑʼʴʰʱʲʷˠˤ˞↓↑→↗↘'̩'ᵻ"

    /**
     * char → token id. Built with last-wins semantics to match Python dict
     * construction (the table contains duplicate `"` and `'` entries).
     */
    val charToId: Map<Char, Int> =
        run {
            val symbols = PAD + PUNCTUATION + LETTERS + LETTERS_IPA
            val map = HashMap<Char, Int>(symbols.length)
            for ((i, c) in symbols.withIndex()) map[c] = i
            map
        }

    /** Upstream `TextCleaner.__call__`: unknown chars are silently dropped. */
    fun encode(text: String): List<Int> = text.mapNotNull { charToId[it] }

    /**
     * Upstream `basic_english_tokenize`: `re.findall(r"\w+|[^\w\s]", text)` joined
     * with single spaces. Python's `\w` is Unicode (`str.isalnum()` + `_`), so
     * IPA words like "həˈloʊ" stay ONE token — a Java ASCII `\w` would fragment
     * them and insert spaces into the phoneme stream. Implemented with explicit
     * character classes instead of a regex to keep the Python semantics exact
     * (Java `\w` + `UNICODE_CHARACTER_CLASS` also matches combining marks, which
     * Python does not).
     */
    fun basicEnglishTokenize(text: String): String {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        for (c in text) {
            when {
                isWordChar(c) -> {
                    current.append(c)
                }

                c.isWhitespace() -> {
                    if (current.isNotEmpty()) {
                        tokens.add(current.toString())
                        current.setLength(0)
                    }
                }

                else -> {
                    if (current.isNotEmpty()) {
                        tokens.add(current.toString())
                        current.setLength(0)
                    }
                    tokens.add(c.toString())
                }
            }
        }
        if (current.isNotEmpty()) tokens.add(current.toString())
        return tokens.joinToString(" ")
    }

    /** Python `str.isalnum()` + `_` — matches upstream `\w` for Unicode text. */
    private fun isWordChar(c: Char): Boolean =
        c == '_' ||
            Character.isLetterOrDigit(c) ||
            c.category == CharCategory.OTHER_NUMBER ||
            c.category == CharCategory.LETTER_NUMBER

    /** Upstream framing: `[0] + ids + [10, 0]`. */
    fun wrap(ids: List<Int>): List<Int> = listOf(PAD_TOKEN_ID) + ids + listOf(END_TOKEN_ID, PAD_TOKEN_ID)

    /** Full frontend: raw eSpeak phoneme string → input_ids. */
    fun tokensFromPhonemes(phonemeString: String): List<Int> = wrap(encode(basicEnglishTokenize(phonemeString)))

    /** Upstream `ref_id = min(len(text), voices[voice].shape[0] - 1)`. */
    fun styleRowFor(
        textLen: Int,
        numVectors: Int,
    ): Int = minOf(textLen, numVectors - 1).coerceAtLeast(0)

    // ---- config.json (KittenML 0.8 bundle) ----

    data class KittenConfig(
        val modelFile: String? = null,
        val speedPriors: Map<String, Float> = emptyMap(),
        val voiceAliases: Map<String, String> = emptyMap(),
    ) {
        /** Upstream: `if voice in self.voice_aliases: voice = self.voice_aliases[voice]`. */
        fun resolveVoice(voice: String): String = voiceAliases[voice] ?: voice

        /** Upstream: `if voice in self.speed_priors: speed = speed * self.speed_priors[voice]`. */
        fun applySpeedPrior(
            voice: String,
            speed: Float,
        ): Float = speed * (speedPriors[voice] ?: 1f)

        companion object {
            val EMPTY = KittenConfig()
        }
    }

    /** Parse the bundle `config.json` (best-effort: malformed/absent → EMPTY). */
    fun parseConfig(json: String): KittenConfig? =
        try {
            val obj = Gson().fromJson(json, JsonObject::class.java) ?: return null
            val priors = mutableMapOf<String, Float>()
            obj.getAsJsonObject("speed_priors")?.entrySet()?.forEach { (k, v) ->
                runCatching { priors[k] = v.asFloat }
            }
            val aliases = mutableMapOf<String, String>()
            obj.getAsJsonObject("voice_aliases")?.entrySet()?.forEach { (k, v) ->
                runCatching { aliases[k] = v.asString }
            }
            KittenConfig(
                modelFile = obj.get("model_file")?.asString,
                speedPriors = priors,
                voiceAliases = aliases,
            )
        } catch (_: Throwable) {
            null
        }
}
