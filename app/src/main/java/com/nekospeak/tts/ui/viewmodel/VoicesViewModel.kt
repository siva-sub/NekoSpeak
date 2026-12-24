package com.nekospeak.tts.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nekospeak.tts.data.PrefsManager
import com.nekospeak.tts.data.VoiceDefinitions
import com.nekospeak.tts.support.SupportLogStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

data class Voice(
    val id: String,
    val name: String,
    val language: String,
    val gender: String, // "Male", "Female", "Neutral", or "Cloned"
    val region: String, // "US", "UK", "CN", etc.
    val downloadState: com.nekospeak.tts.data.DownloadState = com.nekospeak.tts.data.DownloadState.Downloaded,
    val downloadProgress: Float = 0f,
    val metadata: com.nekospeak.tts.data.VoiceInfo? = null,
    val isCloned: Boolean = false, // True for user-cloned voices that can be deleted
    val modelType: String = "", // Engine model ID: "kokoro_v1.0", "pocket_v1", "piper_...", "kitten_nano"
)

enum class ViewMode {
    LIST,
    GRID,
}

enum class VoiceSortOption(
    val displayName: String,
) {
    NAME("Name"),
    LANGUAGE("Language"),
}

class VoicesViewModel(
    application: Application,
) : AndroidViewModel(application) {
    data class UiState(
        val filteredVoices: List<Voice> = emptyList(),
        val isLoading: Boolean = true,
        val searchQuery: String = "",
        val showFilters: Boolean = false,
        val viewMode: ViewMode = ViewMode.LIST,
        val selectedVoiceId: String? = null,
        // Filters
        val selectedLanguage: String? = null,
        val selectedGender: String? = null,
        val selectedRegion: String? = null,
        val selectedQuality: String? = null, // For Piper: x_low, low, medium, high
        val sortBy: VoiceSortOption = VoiceSortOption.NAME,
        val availableLanguages: List<String> = emptyList(),
        val availableRegions: List<String> = emptyList(),
        val availableQualities: List<String> = emptyList(),
        // Processing status for voice encoding feedback
        val processingStatus: String? = null, // e.g., "Encoding celebrity voice: Oprah Winfrey..."
        val cloneErrorMessage: String? = null,
        val cloneNotice: String? = null,
        val newPocketVoice: String? = null,
        val canClone: Boolean = false,
        val model: String? = null,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val context: Context get() = getApplication<Application>().applicationContext
    private val inventory by lazy { VoiceInventory(context, voiceDownloader) }
    private val voiceDownloader by lazy {
        com.nekospeak.tts.data
            .VoiceDownloader(context)
    }


    // Dynamic source
    private var allVoices: List<Voice> = emptyList()
    private var lastLoadedModel: String? = null
    private var catalogVersion = 0L
    private val pocketTransfers = mutableSetOf<String>()

    init {
        loadVoices()
        startPollLoop()
        observePrefsChanges()
        observeEncodingStatus()
    }

    private fun observePrefsChanges() {
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(500)
                val prefs = PrefsManager.forApp(context)
                val currentModel = prefs.currentModel
                if (lastLoadedModel != null && lastLoadedModel != currentModel) {
                    // Model changed externally (e.g., from Settings), reload voices
                    loadVoices()
                }
            }
        }
    }

    // Collecting status from PocketVoiceRepository (singleton)
    private fun observeEncodingStatus() {
        viewModelScope.launch {
            com.nekospeak.tts.data.PocketVoiceRepository.encodingStatus.collect { status ->
                _uiState.update { it.copy(processingStatus = status) }
            }
        }
    }

    private fun startPollLoop() {
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(1000)
                // Refresh status only if Piper mode
                val prefs = PrefsManager.forApp(context)
                if (prefs.currentModel.startsWith("piper")) {
                    refreshPiperStatuses()
                }
            }
        }
    }

    private suspend fun refreshPiperStatuses() {
        val snapshot = allVoices
        val current = catalogVersion
        val updated = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { inventory.piperStatuses(snapshot) }
        if (current == catalogVersion && snapshot === allVoices && updated != snapshot) {
            allVoices = updated
            applyFilters()
        }
    }

    fun downloadVoice(voice: Voice) {
        // Handle celebrity voices
        if (VoiceDefinitions.requiresDownload(voice.id)) {
            downloadCelebrityVoice(voice.id)
            return
        }

        // Handle Piper voices
        val meta = voice.metadata ?: return
        viewModelScope.launch {
            voiceDownloader.downloadVoice(voice.id, meta.onnxUrl, meta.jsonUrl)
            refreshPiperStatuses() // Optimistic update
        }
    }

    fun loadVoices() {
        viewModelScope.launch {
            val prefs = PrefsManager.forApp(context)
            val currentModel = prefs.currentModel
            lastLoadedModel = currentModel
            val revision = ++catalogVersion
            val (loaded, canClone) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val rows = inventory.load(currentModel)
                (if (currentModel.startsWith("piper")) inventory.piperStatuses(rows) else rows) to
                    (currentModel == "pocket_v1" && com.nekospeak.tts.data.ModelRepository.isInstalled(context,currentModel))
            }
            if (revision != catalogVersion || prefs.currentModel != currentModel) return@launch
            allVoices = loaded.map { voice ->
                if (voice.id in pocketTransfers && voice.modelType == "pocket_v1") voice.copy(downloadState = com.nekospeak.tts.data.DownloadState.Downloading) else voice
            }


            // Auto-fix filters if they are invalid for the current model
            val currentRegion = _uiState.value.selectedRegion
            if (currentRegion == "UK" && allVoices.none { it.region == "UK" }) {
                _uiState.update { it.copy(selectedRegion = null) }
            }

            // Validate selected voice
            val currentVoiceId = prefs.currentVoice
            val isValid = allVoices.any { it.id == currentVoiceId }

            val voiceToSelect = currentVoiceId.takeIf { isValid }
                ?: com.nekospeak.tts.data.SpeechModelDefaults.voice(currentModel)

            _uiState.update {
                it.copy(
                    isLoading = false,
                    model = currentModel, canClone = canClone,
                    availableLanguages = allVoices.map { v -> v.language }.distinct().sorted(),
                    availableRegions = allVoices.map { v -> v.region }.distinct().sorted(),
                    // Extract quality from Piper voice names (e.g., "Amy (low)" -> "low")
                    availableQualities =
                        allVoices
                            .mapNotNull { v ->
                                val match = Regex("\\(([^)]+)\\)").find(v.name)
                                match?.groupValues?.getOrNull(1)
                            }.distinct()
                            .sortedBy {
                                when (it) {
                                    "x_low" -> 0
                                    "low" -> 1
                                    "medium" -> 2
                                    "high" -> 3
                                    else -> 4
                                }
                            },
                    selectedVoiceId = voiceToSelect,
                )
            }
            applyFilters()
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        applyFilters()
    }

    fun toggleFilters() {
        _uiState.update { it.copy(showFilters = !it.showFilters) }
    }

    fun setViewMode(mode: ViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
    }

    fun selectVoice(voiceId: String) {
        val voice = allVoices.find { it.id == voiceId }

        // Check if this is a celebrity voice that needs download
        if (VoiceDefinitions.requiresDownload(voiceId)) {
            if (!com.nekospeak.tts.data.PocketVoiceRepository
                    .isDownloaded(context, voiceId)
            ) {
                // Trigger download for celebrity voice
                downloadCelebrityVoice(voiceId)
                return
            }
        }

        // Only select if downloaded
        if (voice != null && voice.downloadState == com.nekospeak.tts.data.DownloadState.Downloaded) {
            _uiState.update { it.copy(selectedVoiceId = voiceId) }
            val prefs = PrefsManager.forApp(context)
            prefs.selectModel(voice.modelType, voiceId)
        }
    }

    /**
     * Download a celebrity voice from HuggingFace.
     */
    fun downloadCelebrityVoice(voiceId: String) {
        viewModelScope.launch {
            if (!pocketTransfers.add(voiceId)) return@launch
            fun showTransfer(state: com.nekospeak.tts.data.DownloadState) {
                allVoices = allVoices.map { if (it.id == voiceId && it.modelType == "pocket_v1") it.copy(downloadState = state) else it }
                applyFilters()
            }
            showTransfer(com.nekospeak.tts.data.DownloadState.Downloading)
            com.nekospeak.tts.data.PocketVoiceRepository.downloadVoice(context, voiceId) { success ->
                viewModelScope.launch {
                    pocketTransfers.remove(voiceId)
                    if (success) loadVoices() else showTransfer(com.nekospeak.tts.data.DownloadState.NotDownloaded)
                }
            }
        }
    }


    fun selectLanguage(language: String?) {
        _uiState.update { it.copy(selectedLanguage = language) }
        applyFilters()
    }

    fun selectGender(gender: String?) {
        _uiState.update { it.copy(selectedGender = gender) }
        applyFilters()
    }

    fun selectRegion(region: String?) {
        _uiState.update { it.copy(selectedRegion = region) }
        applyFilters()
    }

    fun clearFilters() {
        _uiState.update {
            it.copy(
                searchQuery = "",
                selectedLanguage = null,
                selectedGender = null,
                selectedRegion = null,
                selectedQuality = null,
            )
        }
        applyFilters()
    }

    /**
     * Set processing status message to show in the UI.
     * Pass null to clear the status.
     */
    fun setProcessingStatus(status: String?) {
        _uiState.update { it.copy(processingStatus = status) }
    }

    fun selectQuality(quality: String?) {
        _uiState.update { it.copy(selectedQuality = quality) }
        applyFilters()
    }

    private fun applyFilters() {
        val currentState = _uiState.value
        val query = currentState.searchQuery.lowercase()

        val filtered =
            allVoices.filter { voice ->
                val matchesSearch =
                    voice.name.lowercase().contains(query) ||
                        voice.language.lowercase().contains(query)

                val matchesLang = currentState.selectedLanguage?.let { it == voice.language } ?: true
                val matchesGender = currentState.selectedGender?.let { it == voice.gender } ?: true
                val matchesRegion = currentState.selectedRegion?.let { it == voice.region } ?: true

                // Quality filter for Piper voices
                val matchesQuality =
                    currentState.selectedQuality?.let { quality ->
                        voice.name.contains("($quality)", ignoreCase = true)
                    } ?: true

                matchesSearch && matchesLang && matchesGender && matchesRegion && matchesQuality
            }

        val sorted =
            when (currentState.sortBy) {
                VoiceSortOption.NAME -> filtered.sortedBy { it.name }
                VoiceSortOption.LANGUAGE -> filtered.sortedBy { it.language }
            }

        _uiState.update { it.copy(filteredVoices = sorted) }
    }

    fun getSampleTextForVoice(voiceId: String?): String {
        if (voiceId?.startsWith("reverb:") == true) return when (voiceId.substringAfter(':').substringBefore('_')) {
            "fr" -> "Les enfants vont à la maison."; "es" -> "Las flores rojas están en el jardín."; "de" -> "Die Kinder gehen heute in den Garten."; "it" -> "Oggi i bambini vanno in giardino."; "pt" -> "As flores vermelhas estão no jardim."; "pl" -> "Dzieci idą dziś do ogrodu."; else -> "The red flowers are in the garden."
        }
        if (voiceId?.startsWith("indic:") == true || voiceId?.startsWith("mithi:") == true) {
            return com.nekospeak.tts.data.IndicSamples.byLanguage[voiceId.split(':')[1]] ?: "Please bring the red flowers inside."
        }
        if (voiceId?.substringBefore('@')?.startsWith("supertonic_") == true && voiceId.substringAfter('@', "").startsWith("ru")) {
            return "Привет, я NekoSpeak."
        }
        val voice = allVoices.find { it.id == voiceId } ?: return "Hello, I am NekoSpeak."
        val lang = voice.language.lowercase()

        return when {
            lang.startsWith("ta") || lang.contains("tamil") -> "வணக்கம், நான் NekoSpeak."
            lang.startsWith("es") || lang.contains("spanish") -> "Hola, soy NekoSpeak."
            lang.startsWith("fr") || lang.contains("french") -> "Bonjour, je suis NekoSpeak."
            lang.startsWith("de") || lang.contains("german") -> "Hallo, ich bin NekoSpeak."
            lang.startsWith("it") || lang.contains("italian") -> "Ciao, sono NekoSpeak."
            lang.startsWith("ja") || lang.contains("japanese") -> "こんにちは、NekoSpeakです。"
            lang.startsWith("zh") || lang.contains("chinese") -> "你好，我是NekoSpeak。"
            lang.startsWith("ko") || lang.contains("korean") -> "안녕하세요, 저는 NekoSpeak입니다."
            lang.startsWith("vi") || lang.contains("vietnamese") -> "Xin chao, toi la NekoSpeak."
            lang.startsWith("hi") || lang.contains("hindi") -> "Namaste, main NekoSpeak hoon."
            lang.startsWith("pt") || lang.contains("portuguese") -> "Ola, eu sou o NekoSpeak."
            lang.startsWith("ru") || lang.contains("russian") -> "Привет, я NekoSpeak."
            else -> "Hello, I am NekoSpeak."
        }
    }

    private val clones by lazy { PocketCloneOperations(context) }
    private val encoderLock = kotlinx.coroutines.sync.Mutex()

    fun importClone(uri: android.net.Uri, name: String) = startClone(name) { clones.import(uri) }
    fun cloneVoice(draftId: String, name: String) = startClone(name) { draftId }

    private fun startClone(name: String, claimInput: () -> String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            encoderLock.withLock {
                _uiState.update { it.copy(isLoading = true, cloneErrorMessage = null, processingStatus = "Encoding voice: $name (this may take a moment)...") }
                try {
                    val start = android.os.SystemClock.elapsedRealtime()
                    val voice = clones.encode(claimInput(), name)
                    val seconds = (android.os.SystemClock.elapsedRealtime()-start)/1000.0
                    _uiState.update { it.copy(newPocketVoice=voice,cloneNotice = "Saved $name on this device (%.1f s).".format(seconds)) }
                    loadVoices()
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (e: Exception) {
                    SupportLogStore.log(context, "PocketClone", "Clone failed", e)
                    _uiState.update { it.copy(cloneErrorMessage = e.message ?: "Voice cloning failed. Please try again with a WAV recording.") }
                } finally {
                    _uiState.update { it.copy(isLoading = false, processingStatus = null) }
                }
            }
        }
    }

    fun clearCloneNotice() { _uiState.update { it.copy(cloneNotice = null,newPocketVoice=null) } }

    fun clearCloneError() {
        _uiState.update { it.copy(cloneErrorMessage = null) }
    }

    /**
     * Delete a cloned voice.
     */
    fun deleteClonedVoice(target: Voice) {
        if (!target.isCloned) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val voiceId = target.id
                val removed = if (target.modelType == "pocket_v1") {
                    val ok = clones.delete(voiceId)
                    if (!com.nekospeak.tts.data.PocketCloneFiles.exists(context.filesDir, voiceId)) {
                        val prefs = PrefsManager.forApp(context)
                        if (prefs.currentModel == "pocket_v1" && prefs.currentVoice == voiceId) prefs.currentVoice = "alba"
                    }
                    ok
                } else com.nekospeak.tts.data.NativeCloneVoices.removeSaved(context, target.modelType, voiceId)
                if (!removed) _uiState.update { it.copy(cloneErrorMessage = "Could not remove all voice files. Please retry.") }
                loadVoices()
            } catch (e: Exception) {
                _uiState.update { it.copy(cloneErrorMessage = "Could not delete this voice. Please retry.") }
                android.util.Log.e("VoicesViewModel", "Error deleting cloned voice", e)
            }
        }
    }
}
