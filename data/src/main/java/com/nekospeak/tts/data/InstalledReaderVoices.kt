package com.nekospeak.tts.data

import android.content.Context
import java.io.File

/** Lightweight inventory used by Android Settings before native inference is ready. No graph loading. */
object InstalledReaderVoices {
    fun names(context: Context, model: String): List<String>? {
        if (!DistributionModels.allows(model)) return emptyList()
        fun file(relative: String) = File(context.filesDir,relative).let { it.isFile && it.length() > 0 }
        return when (SpeechModelIdentity.from(model)) {
            SpeechModelIdentity.PhononMultilingual -> if(ModelRepository.isInstalled(context,model))PhononLibrary.available(context).map{it.multiId} else emptyList()
            SpeechModelIdentity.Pocket -> {
                val files = ModelRepository.models.first { it.id == model }.files
                if (!files.filterNot { it.fileName.startsWith("pocket/voices/") }.all { file(it.fileName) }) return emptyList()
                val stock = VoiceDefinitions.POCKET_VOICES.map { it.id }.filter { file("pocket/voices/$it.wav") }
                val extra = VoiceDefinitions.CELEBRITY_VOICES.filter { PocketVoiceRepository.isDownloaded(context,it.id) }.map { it.id }
                val clones = File(context.filesDir,"pocket/cloned_voices").listFiles().orEmpty().filter {
                    it.extension == "bin" && it.length() > 0 && PocketCloneFiles.exists(context.filesDir,it.nameWithoutExtension)
                }.map { it.nameWithoutExtension }.sorted()
                stock + extra + clones
            }
            SpeechModelIdentity.PiperVoice -> {
                val v = model.removePrefix("piper_")
                if (model == EngineSelection.BUNDLED_PIPER || VoiceRepository(context).getDownloadState(v) == DownloadState.Downloaded) listOf(v) else emptyList()
            }
            SpeechModelIdentity.Kokoro -> if(ModelRepository.isInstalled(context,model)) KokoroVoiceCatalog.loadAvailableVoiceIds(context) else emptyList()
            SpeechModelIdentity.Supertonic -> {
                if(!ModelRepository.isInstalled(context,model))return emptyList()
                VoiceDefinitions.SUPERTONIC_VOICES.map { it.id }.filter { file("supertonic/v3/voice_styles/${it.removePrefix("supertonic_")}.json") }.flatMap(SupertonicLocales::aliases)
            }
            SpeechModelIdentity.Reverb, SpeechModelIdentity.Mithi, SpeechModelIdentity.IndicTiny, SpeechModelIdentity.Kitten2, SpeechModelIdentity.Phonon, SpeechModelIdentity.ParadeeEnglish ->
                if (ModelRepository.isInstalled(context,model)) VoiceDefinitions.getVoicesForModel(model).map { it.id }+NativeCloneVoices.ids(context,model) else emptyList()
            else -> null // Engines with dynamic native banks retain their existing resolver.
        }
    }
}
