package com.nekospeak.tts.data

data class ReaderVoiceChoice(val model: String, val voice: String)

data class ReaderBank(val model: String, val voices: List<String>)

/** Pure selection: neither detection, downloads, preferences nor model constructors belong here. */
object BlindReaderPolicy {
    fun choices(
        language: String,
        pin: ReaderVoiceChoice?,
        requested: String?,
        saved: String,
        banks: Sequence<ReaderBank>,
        locale: (String) -> String,
    ): Sequence<ReaderVoiceChoice> = sequence {
        val seen = mutableSetOf<String>()
        for (bank in banks) {
            if (!seen.add(bank.model)) continue
            val matching = bank.voices.filter { locale(it) == language }
            if (matching.isEmpty()) continue
            val voice =
                listOfNotNull(pin?.takeIf { it.model == bank.model }?.voice, requested, saved)
                    .firstOrNull { it in matching } ?: matching.first()
            yield(ReaderVoiceChoice(bank.model, voice))
        }
    }
}
