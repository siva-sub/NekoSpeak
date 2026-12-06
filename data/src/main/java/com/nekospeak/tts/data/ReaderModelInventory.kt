package com.nekospeak.tts.data

import android.content.Context
import java.io.File

/**
 * Enumerate the registered banks lazily. New catalog models contribute installed voice metadata,
 * not reader-specific branches.
 */
class ReaderModelInventory(private val context: Context) {
    private fun installed(model: String): List<String> {
        InstalledReaderVoices.names(context, model)?.let {
            return it
        }
        if (!ModelRepository.isInstalled(context, model)) return emptyList()
        if(model==PhononLibrary.MULTI)return PhononLibrary.available(context).map{it.multiId}
        return if (model == "kokoro_v1.0") KokoroVoiceCatalog.loadAvailableVoiceIds(context)
        else VoiceDefinitions.getVoicesForModel(model).map { it.id }
    }

    fun banks(
        selected: String,
        pinned: String?,
        live: List<String>,
        continuing: String? = null,
    ): Sequence<ReaderBank> = sequence {
        yieldAll(listOfNotNull(pinned, continuing, selected, EngineSelection.BUNDLED_PIPER))
        yieldAll(ModelRepository.speechModels.map { it.id })
        for (dir in
            listOfNotNull(
                context.getExternalFilesDir("piper_downloads"),
                File(context.filesDir, "piper"),
            )) for (f in dir.listFiles().orEmpty()) if (f.name.endsWith(".onnx"))
            yield("piper_${f.name.removeSuffix(".onnx")}")
    }
        .filter(DistributionModels::allows)
        .distinct()
        .map { id ->
            ReaderBank(
                id,
                if (id == selected && live.isNotEmpty()) (live + installed(id)).distinct()
                else installed(id),
            )
        }
}
