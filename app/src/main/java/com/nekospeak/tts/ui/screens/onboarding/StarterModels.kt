package com.nekospeak.tts.ui.screens.onboarding

import android.content.Context
import com.nekospeak.tts.data.DistributionModels
import com.nekospeak.tts.data.KokoroVoiceCatalog
import com.nekospeak.tts.data.ModelRepository
import com.nekospeak.tts.data.VoiceDefinition

internal interface StarterDownloads {
    fun installed(context: Context, id: String): Boolean
    suspend fun transfer(context: Context, id: String, progress: (com.nekospeak.tts.data.ModelFileProgress) -> Unit): String?
}

internal object LocalStarterDownloads : StarterDownloads {
    override fun installed(context: Context, id: String) =
        DistributionModels.allows(id) &&
            (id == "piper_en_US-amy-low" || ModelRepository.isInstalled(context, id))

    override suspend fun transfer(context: Context, id: String, progress: (com.nekospeak.tts.data.ModelFileProgress) -> Unit): String? {
        var error: String? = null
        ModelRepository.downloadModel(context, id, progress) { ok ->
            if (!ok) error = ModelRepository.getDownloadError(id) ?: "Could not finish the download. Check your connection and try again."
        }
        return error
    }
}

internal fun starterVoices(context: Context, modelId: String): List<VoiceDefinition> =
            if (!DistributionModels.allows(modelId)) emptyList()
            else if (modelId.startsWith("piper")) {
                listOf(
                    com.nekospeak.tts.data
                        .VoiceDefinition("en_US-amy-low", "Amy (Low)", "Female", "US", null, null, "piper"),
                )
            } else if (modelId == "pocket_v1") {
                // Show only bundled voices for onboarding (not celebrity voices)
                com.nekospeak.tts.data.VoiceDefinitions.pocketPresets(context)
            } else if(modelId==com.nekospeak.tts.data.PhononLibrary.MULTI){
                val available=com.nekospeak.tts.data.PhononLibrary.available(context).map{it.multiId}.toSet()
                com.nekospeak.tts.data.VoiceDefinitions.getVoicesForModel(modelId).filter{it.id in available}
            } else if (modelId == "kokoro_v1.0") {
                KokoroVoiceCatalog.getVoiceDefinitions(context)
            } else {
                com.nekospeak.tts.data.VoiceDefinitions
                    .getVoicesForModel(modelId)
            }
