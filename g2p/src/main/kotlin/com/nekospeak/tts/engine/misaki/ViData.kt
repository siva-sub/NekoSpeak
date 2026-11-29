package com.nekospeak.tts.engine.misaki

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * Data tables for the Vietnamese misaki port, generated verbatim from upstream by
 * `scripts/g2p/gen_vi_fixtures.py`.
 *
 * Everything here is produced by EXECUTING upstream (`misaki/vi.py` +
 * `misaki/vi_cleaner/` + `underthesea`) and dumping the resulting dicts, regex
 * strings and character classes. Nothing is hand-transcribed, because characters
 * that look identical are frequently not.
 *
 * The generated files live in `app/src/main/assets/misaki/vi/`.
 */
class ViData private constructor(
    val abbreviations: Map<String, String>,
    val acronyms: Map<String, String>,
    val currency: Map<String, String>,
    val measurements: Map<String, String>,
    val letters: Map<String, String>,
    val hardcodedAcronyms: Set<String>,
    val tokenMap: Map<String, String>,
    val regexes: Map<String, Regex>,
    val vietnameseSet: Set<Char>,
    val characterMap: Map<String, String>,
    val tokenizerPattern: Regex,
    val tables: ViTables,
) {
    /** `vi.py`'s syllable conversion dictionaries. */
    class ViTables(
        val onsets: Map<String, String>,
        val nuclei: Map<String, String>,
        val offglides: Map<String, String>,
        val onglides: Map<String, String>,
        val onoffglides: Map<String, String>,
        val codas: Map<String, String>,
        val tonesP: Map<String, String>,
        val gi: Map<String, String>,
        val qu: Map<String, String>,
        val enLetters: Map<String, String>,
        val viLetters: Map<String, String>,
    )

    companion object {
        private val mapType = object : TypeToken<LinkedHashMap<String, String>>() {}.type

        /** Read the generated assets from a directory (used by the parity test). */
        fun fromDirectory(dir: File): ViData = load { name -> File(dir, name).readText() }


        /**
         * @param read maps a generated asset name (e.g. `vi_acronyms.json`) to its JSON
         *   text. Android callers pass `context.assets.open("misaki/vi/$name")`.
         */
        fun load(read: (String) -> String): ViData {
            val gson = Gson()

            fun map(name: String): Map<String, String> = gson.fromJson<LinkedHashMap<String, String>>(read(name), mapType)

            val regexes = LinkedHashMap<String, Regex>()
            for ((key, value) in map("vi_regex_patterns.json")) {
                regexes[key] = unicodeRegex(value)
            }

            val charsets = JsonParser.parseString(read("vi_charsets.json")).asJsonObject
            val vietnameseSet = charsets.get("vietnamese_set").asString.toSet()
            val tokenizerPattern = unicodeRegex(charsets.get("tokenizer_pattern").asString)
            val characterMap =
                gson.fromJson<LinkedHashMap<String, String>>(
                    charsets.get("char_map"),
                    mapType,
                )
            val hardcoded =
                gson.fromJson<List<String>>(
                    read("vi_hardcoded_acronyms.json"),
                    object : TypeToken<List<String>>() {}.type,
                )
            val rawTables = JsonParser.parseString(read("vi_g2p_tables.json")).asJsonObject

            fun table(name: String): Map<String, String> = gson.fromJson(rawTables.get(name), mapType)

            return ViData(
                abbreviations = map("vi_abbreviations.json"),
                acronyms = map("vi_acronyms.json"),
                currency = map("vi_currency.json"),
                measurements = map("vi_measurements.json"),
                letters = map("vi_letters.json"),
                hardcodedAcronyms = hardcoded.toSet(),
                tokenMap = map("underthesea_token_map.json"),
                regexes = regexes,
                vietnameseSet = vietnameseSet,
                characterMap = characterMap,
                tokenizerPattern = tokenizerPattern,
                tables =
                    ViTables(
                        onsets = table("onsets"),
                        nuclei = table("nuclei"),
                        offglides = table("offglides"),
                        onglides = table("onglides"),
                        onoffglides = table("onoffglides"),
                        codas = table("codas"),
                        tonesP = table("tones_p"),
                        gi = table("gi"),
                        qu = table("qu"),
                        enLetters = table("en_letters"),
                        viLetters = table("vi_letters"),
                    ),
            )
        }
    }
}
