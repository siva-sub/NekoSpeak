package com.nekospeak.tts.data

/** Controls actually consumed by registered inference paths; unknown IDs expose none. */
val SpeechModelIdentity.hasThreadSetting: Boolean
    get() =
        this in
            setOf(
                SpeechModelIdentity.Kokoro,
                SpeechModelIdentity.Kitten,
                SpeechModelIdentity.Kitten2,
                SpeechModelIdentity.Pocket,
                SpeechModelIdentity.Supertonic,
                SpeechModelIdentity.PiperVoice,
                SpeechModelIdentity.LegacyPiper,
            )

val SpeechModelIdentity.hasTokenBuffer: Boolean
    get() = this == SpeechModelIdentity.Kokoro || this == SpeechModelIdentity.Kitten

val SpeechModelIdentity.hasPreviewSpeed: Boolean
    get() =
        this in
            setOf(
                SpeechModelIdentity.Kokoro,
                SpeechModelIdentity.Mithi,
                SpeechModelIdentity.IndicTiny,
                SpeechModelIdentity.Supertonic,
                SpeechModelIdentity.Kitten,
                SpeechModelIdentity.Kitten2,
                SpeechModelIdentity.ParadeeEnglish,
                SpeechModelIdentity.PiperVoice,
                SpeechModelIdentity.LegacyPiper,
            )
