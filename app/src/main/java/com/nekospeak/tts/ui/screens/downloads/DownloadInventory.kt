package com.nekospeak.tts.ui.screens.downloads

import android.content.Context
import com.nekospeak.tts.data.*

/** File and transfer operations for Downloads. Installation never changes the selected speech model. */
internal interface DownloadInventory {
    val engines: List<ModelInfo>
    val components: List<ModelInfo>
    fun downloadedVoices(): List<VoiceInfo>
    fun installed(id: String): Boolean
    fun lastError(id: String): String?
    suspend fun download(id: String, progress: (ModelFileProgress) -> Unit): String?
    fun removeModel(id: String)
    fun removeVoice(id: String)
}

internal class LocalDownloadInventory(private val context: Context) : DownloadInventory {
    private val voices = VoiceRepository(context)
    override val engines get() = ModelRepository.speechModels
    override val components get() = ModelRepository.languageComponents
    override fun downloadedVoices() = voices.getDownloadedVoices()
    override fun installed(id: String) = ModelRepository.isInstalled(context, id)
    override fun lastError(id: String) = ModelRepository.getDownloadError(id)
    override fun removeModel(id: String) { ModelRepository.deleteModel(context, id) }
    override fun removeVoice(id: String) { voices.deleteVoice(id) }
    override suspend fun download(id: String, progress: (ModelFileProgress) -> Unit): String? {
        var error: String? = null
        ModelRepository.downloadModel(context, id, progress) { success ->
            if (!success) error = lastError(id) ?: "This download is already running. Try again when it finishes."
        }
        return error
    }
}
