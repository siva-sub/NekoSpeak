package com.nekospeak.tts.data

/** Pocket can load saved recordings that are absent from its in-memory list. */
fun synthesisVoice(
    modelId: String,
    requested: String?,
    available: List<String>,
    saved: String,
    persistedClone: (String) -> Boolean = { false },
): String? =
    when {
        requested != null && requested in available -> requested
        SpeechModelIdentity.from(modelId) == SpeechModelIdentity.Pocket &&
            requested != null &&
            persistedClone(requested) -> requested
        SpeechModelIdentity.from(modelId) == SpeechModelIdentity.Pocket -> saved
        saved in available -> saved
        else -> available.firstOrNull()
    }
