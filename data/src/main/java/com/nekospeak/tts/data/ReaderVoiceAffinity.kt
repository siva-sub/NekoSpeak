package com.nekospeak.tts.data

/**
 * Only claim the same speaker for known shared presets. A catalog trait is not an acoustic
 * measurement.
 */
object ReaderVoiceAffinity {
    fun definition(v: ReaderVoiceChoice) =
        VoiceDefinitions.getVoicesForModel(v.model).firstOrNull {
            it.id == v.voice.substringBefore('@')
        }

    private val reverbReference = Regex("reverb:(?:en|de|es|fr|it|pl|pt)_(c[a-f0-9]{32})")

    fun speaker(v: ReaderVoiceChoice): String? =
        when {
            v.model == "reverb_q8" ->
                reverbReference.matchEntire(v.voice)?.let { "reverb:" + it.groupValues[1] }
            v.model == "supertonic" &&
                definition(v) != null &&
                ('@' !in v.voice || v.voice.substringAfter('@') in SupertonicLocales.languages) ->
                v.voice.substringBefore('@')
            v.model.startsWith("mithi_") && v.voice.startsWith("mithi:") && definition(v) != null ->
                v.model + ":" + v.voice.substringAfterLast(':')
            else -> null
        }

    fun same(a: ReaderVoiceChoice, b: ReaderVoiceChoice) =
        a == b || (speaker(a) != null && speaker(a) == speaker(b))

    fun gender(v: ReaderVoiceChoice) =
        definition(v)?.gender?.takeIf { it == "Male" || it == "Female" }

    fun ranked(anchor: ReaderVoiceChoice, bank: ReaderBank): ReaderBank {
        val family = speaker(anchor)
        val gender = gender(anchor)
        val defs = VoiceDefinitions.getVoicesForModel(bank.model).associateBy { it.id }
        return bank.copy(
            voices =
                bank.voices.sortedByDescending {
                    val other = ReaderVoiceChoice(bank.model, it)
                    when {
                        family != null && family == speaker(other) -> 2
                        gender != null && defs[it.substringBefore('@')]?.gender == gender -> 1
                        else -> 0
                    }
                },
        )
    }
}
