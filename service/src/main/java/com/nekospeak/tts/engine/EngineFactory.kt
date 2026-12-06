package com.nekospeak.tts.engine

import android.content.Context
import com.nekospeak.tts.data.forRequest
import com.nekospeak.tts.data.DistributionModels
import com.nekospeak.tts.data.EngineSelection
import com.nekospeak.tts.data.PrefsManager
import com.nekospeak.tts.data.SpeechModelIdentity

/** Compatibility entry point: only construction of the removed family repairs its saved preference. */
object EngineFactory {
    internal fun createRequestEngine(context: Context, modelId: String): TtsEngine {
        require(DistributionModels.permitsExternalId(modelId)) { "Model not available for external requests" }
        val settings = PrefsManager(context).forRequest(modelId)
        return EngineProviders.create(context, modelId, settings)
    }

    fun createEngine(context: Context, modelId: String? = null): TtsEngine {
        val prefs = PrefsManager(context) // Respect caller-provided storage contexts.
        val selected = modelId ?: prefs.currentModel
        require(DistributionModels.allows(selected)) { "Model not available in this edition" }
        if (SpeechModelIdentity.from(selected) == SpeechModelIdentity.RemovedOmniVoice) {
            prefs.currentModel = EngineSelection.DEFAULT
        }
        return EngineProviders.create(context, selected, prefs)
    }
}
