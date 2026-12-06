package com.nekospeak.tts.ui.viewmodel

import android.content.Context
import com.nekospeak.tts.data.*
import com.nekospeak.tts.engine.pocket.PocketVoiceState
import java.io.File

/** A read-only view of the current on-device voice inventory. The caller schedules disk work. */
internal class VoiceInventory(private val context: Context, private val voiceDownloader: VoiceDownloader) {
    private val voiceRepo = VoiceRepository(context)

    private val kittenVoices =
        listOf(
            Voice("expr-voice-2-f", "Kitten F2", "en-us", "Female", "US", modelType = "kitten_nano"),
            Voice("expr-voice-2-m", "Kitten M2", "en-us", "Male", "US", modelType = "kitten_nano"),
            Voice("expr-voice-3-f", "Kitten F3", "en-us", "Female", "US", modelType = "kitten_nano"),
            Voice("expr-voice-3-m", "Kitten M3", "en-us", "Male", "US", modelType = "kitten_nano"),
            Voice("expr-voice-4-f", "Kitten F4", "en-us", "Female", "US", modelType = "kitten_nano"),
            Voice("expr-voice-4-m", "Kitten M4", "en-us", "Male", "US", modelType = "kitten_nano"),
            Voice("expr-voice-5-f", "Kitten F5", "en-us", "Female", "US", modelType = "kitten_nano"),
            Voice("expr-voice-5-m", "Kitten M5", "en-us", "Male", "US", modelType = "kitten_nano"),
        )

    fun load(currentModel: String): List<Voice> {
        if (!DistributionModels.allows(currentModel)) return emptyList()
        val installed = ModelRepository.isInstalled(context, currentModel)
        if (DistributionModels.offlineOnly && !installed) return emptyList()
        val voices = loadCatalog(currentModel)
        if (currentModel.startsWith("piper") || installed) return voices
        return voices.map { it.copy(downloadState = DownloadState.NotDownloaded) }
    }

    private fun loadCatalog(currentModel: String): List<Voice> =
        when {
            currentModel == PhononLibrary.MULTI -> PhononLibrary.available(context).map{ Voice(it.multiId,it.name,ReaderVoices.voiceIdToLanguageTag(it.multiId),it.gender.replaceFirstChar(Char::uppercase),it.group,modelType=currentModel, isCloned=PhononLibrary.isCustomVoice(it.multiId)) }
            currentModel == "supertonic" -> {
                val language = SupertonicLocales.locale(PrefsManager.forApp(context).currentVoice).language
                VoiceDefinitions.SUPERTONIC_VOICES.map { def ->
                    Voice(
                        id = SupertonicLocales.voice(def.id,language),
                        name = def.name,
                        language = language,
                        gender = def.gender,
                        region = def.region,
                        downloadState =
                            if (com.nekospeak.tts.data.ModelRepository
                                    .isInstalled(context, "supertonic")
                            ) {
                                com.nekospeak.tts.data.DownloadState.Downloaded
                            } else {
                                com.nekospeak.tts.data.DownloadState.NotDownloaded
                            },
                        modelType = "supertonic",
                    )
                }
            }

            currentModel == SpeechModelIdentity.PARADEE_ENGLISH_ID || SpeechModelIdentity.from(currentModel) == SpeechModelIdentity.Kitten2 || currentModel == PhononImport.ID || SpeechModelIdentity.from(currentModel) in setOf(SpeechModelIdentity.IndicTiny, SpeechModelIdentity.Reverb, SpeechModelIdentity.Mithi) -> VoiceDefinitions.getVoicesForModel(currentModel).map { def ->
                Voice(def.id, def.name, ReaderVoices.voiceIdToLanguageTag(def.id), def.gender, def.region,
                    modelType = currentModel)
            } + NativeCloneVoices.ids(context,currentModel).map{id->Voice(id,NativeCloneVoices.name(context,currentModel,id) ?: "Custom voice", ReaderVoices.voiceIdToLanguageTag(id),"Unknown","",downloadState=DownloadState.Downloaded,modelType=currentModel,
                isCloned=currentModel == NativeCloneVoices.REVERB || PhononLibrary.entries.none { it.localId == id })}
            currentModel == "kitten_nano" -> {
                kittenVoices
            }

            currentModel.startsWith("piper") -> {
                // Load ALL piper voices from repo
                voiceRepo.availableVoices.map { info ->
                    // Parse language name to separate language from country
                    // Format: "English (United States)" -> language="English", region="United States"
                    val languageName = info.languageName
                    val pureLang =
                        if (languageName.contains("(")) {
                            languageName.substringBefore("(").trim()
                        } else {
                            languageName
                        }

                    val countryPart =
                        if (languageName.contains("(")) {
                            languageName.substringAfter("(").substringBefore(")").trim()
                        } else {
                            info.region // Fallback to region code
                        }

                    Voice(
                        id = info.id, // e.g. en_US-amy-low
                        name = "${info.name} (${info.quality})", // e.g. Amy (low)
                        language = pureLang, // e.g. "English"
                        gender = "Unknown", // Metadata doesn't strictly have gender.
                        region = countryPart, // e.g. "United States"
                        metadata = info,
                        downloadState = com.nekospeak.tts.data.DownloadState.NotDownloaded, // Initial, will refresh
                        modelType = "piper_${info.id}",
                    )
                }
            }

            currentModel == "pocket_v1" -> {
                val standardVoices =
                    VoiceDefinitions.pocketPresets(context).map { def ->
                        Voice(
                            id = def.id,
                            name = def.name,
                            language = if (def.region.contains("French")) "fr-fr" else "en-us",
                            gender = def.gender,
                            region = def.region,
                            downloadState = com.nekospeak.tts.data.DownloadState.Downloaded,
                            modelType = "pocket_v1",
                        )
                    }

                // Celebrity voices from HuggingFace (download on-demand)
                val celebrityVoices =
                    VoiceDefinitions.CELEBRITY_VOICES.map { def ->
                        val isDownloaded =
                            com.nekospeak.tts.data.PocketVoiceRepository
                                .isDownloaded(context, def.id)
                        Voice(
                            id = def.id,
                            name = def.name,
                            language = "en-us",
                            gender = def.gender,
                            region = def.region,
                            downloadState =
                                if (isDownloaded) {
                                    com.nekospeak.tts.data.DownloadState.Downloaded
                                } else {
                                    com.nekospeak.tts.data.DownloadState.NotDownloaded
                                },
                            modelType = "pocket_v1",
                        )
                    }

                // Cloned voices from local storage
                val clonedVoices = mutableListOf<Voice>()
                val clonedDir = File(context.filesDir, "pocket/cloned_voices")
                if (clonedDir.exists()) {
                    clonedDir.listFiles()?.filter { it.extension == "bin" }?.forEach { file ->
                        try {
                            val state = PocketVoiceState.fromBytes(file.readBytes())
                            require(state.id == file.nameWithoutExtension && !state.isBundled)
                            clonedVoices.add(
                                Voice(
                                    id = state.id,
                                    name = "${state.displayName} (Cloned)",
                                    language = "en-us",
                                    gender = "Cloned",
                                    region = "Custom",
                                    downloadState = com.nekospeak.tts.data.DownloadState.Downloaded,
                                    isCloned = true,
                                    modelType = "pocket_v1",
                                ),
                            )
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }

                standardVoices + celebrityVoices + clonedVoices
            }

            else -> {
                loadKokoroVoices()
            }
        }

    private fun loadKokoroVoices(): List<Voice> =
        KokoroVoiceCatalog.getVoiceDefinitions(context).map { def ->
            Voice(
                id = def.id,
                name = def.name,
                language = KokoroVoiceCatalog.inferLanguageTag(def.id),
                modelType = "kokoro_v1.0",
                gender = def.gender,
                region = def.region,
                downloadState = com.nekospeak.tts.data.DownloadState.Downloaded,
            )
        }

    fun piperStatuses(voices: List<Voice>): List<Voice> =
        voices.map { voice ->
            if (voice.id.startsWith("piper") || voice.metadata != null) {
                // It's a piper voice
                val status = voiceDownloader.getDownloadStatus(voice.id)
                if (status.state != com.nekospeak.tts.data.DownloadState.NotDownloaded) {
                    // Active or stored download info
                    voice.copy(downloadState = status.state, downloadProgress = status.progress)
                } else {
                    // Fallback to Repo check (Disk existence)
                    val diskState = voiceRepo.getDownloadState(voice.id)
                    voice.copy(
                        downloadState = diskState,
                        downloadProgress =
                            if (diskState ==
                                com.nekospeak.tts.data.DownloadState.Downloaded
                            ) {
                                1f
                            } else {
                                0f
                            },
                    )
                }
            } else {
                voice
            }
        }
}
