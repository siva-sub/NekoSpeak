package com.nekospeak.tts.data

/** F-Droid ships the bundled Paradee bank, not the optional online model catalog. */
object DistributionModels {
    const val offlineOnly = BuildConfig.FDROID_BUILD
    fun allows(model: String) = !offlineOnly || model == SpeechModelIdentity.PARADEE_ENGLISH_ID
    fun permitsExternalId(model: String) = allows(model) && EngineSelection.permitsExternalId(model)
}
