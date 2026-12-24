package com.nekospeak.tts.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.nekospeak.tts.data.ModelFileProgress
import com.nekospeak.tts.data.ModelRepository
import com.nekospeak.tts.data.ModelInfo
import com.nekospeak.tts.data.VoiceInfo
import com.nekospeak.tts.ui.screens.downloads.DownloadInventory
import com.nekospeak.tts.ui.screens.downloads.LocalDownloadInventory
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.nekospeak.tts.i18n.Text

private val REVERB_PRESETS = listOf(
    "de_female_standard",
    "de_male_standard",
    "en_female_narrator",
    "en_female_whisper",
    "en_male_angry",
    "en_male_narrator_1",
    "en_male_narrator_2",
    "es_male_standard_1",
    "es_male_standard_2",
    "fr_female_standard",
    "fr_male_standard",
    "it_male_expressive",
    "it_male_standard",
    "pl_male_standard",
    "pt_female_standard",
    "pt_male_standard",
)

internal data class DownloadUi(
    val file: ModelFileProgress? = null,
    val stopped: Boolean = false,
    val error: String? = null,
    val running: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelManagerScreen(navController: NavController,initialQuery:String="") {
    val context = LocalContext.current
    val inventory = remember(context) { LocalDownloadInventory(context) }
    DownloadsRoute(inventory, initialQuery=initialQuery, onBack = { navController.popBackStack() })
}

@Composable
internal fun DownloadsRoute(inventory: DownloadInventory, initialQuery:String="", onBack: () -> Unit) {
    // Own downloads above lazy items: scrolling a card off-screen must not cancel it.
    val scope = rememberCoroutineScope()
    val downloads = remember { mutableStateMapOf<String, DownloadUi>() }
    val jobs = remember { mutableMapOf<String, Job>() }
    var revision by remember { mutableIntStateOf(0) }
    var pendingDelete by remember { mutableStateOf<ModelInfo?>(null) }
    val downloadedVoices = remember(inventory, revision) { inventory.downloadedVoices() }
    val models = inventory.engines + inventory.components
    val installed = remember(inventory, revision) { models.associate { it.id to inventory.installed(it.id) } }
    var confirmLeave by remember { mutableStateOf(false) }
    val running = downloads.values.any { it.running }
    val back: () -> Unit = { if (running) confirmLeave = true else onBack() }
    BackHandler(enabled = running, onBack = back)
    if (confirmLeave && running) {
        LeaveDownloadsDialog(
            onStay = { confirmLeave = false },
            onLeave = {
                confirmLeave = false
                jobs.values.forEach { it.cancel() }
                onBack()
            },
        )
    }
    LaunchedEffect(running) { if (!running) confirmLeave = false }

    val download: (ModelInfo) -> Unit = { model ->
        if (jobs[model.id]?.isCompleted != false) {
            downloads[model.id] = DownloadUi(running = true)
            jobs[model.id] =
                scope.launch {
                    try {
                        val error = inventory.download(model.id) { file ->
                            downloads[model.id] = DownloadUi(file = file, running = true)
                        }
                        downloads[model.id] = DownloadUi(error = error)
                        revision++
                    } catch (e: CancellationException) {
                        downloads[model.id] = DownloadUi(stopped = true)
                        throw e
                    }
                }
        }
    }

    var awaitingTerms by remember { mutableStateOf<ModelInfo?>(null) }
    val deviceContext=LocalContext.current
    awaitingTerms?.let { model -> com.nekospeak.tts.ui.screens.settings.PhononTermsDialog(model.id,{awaitingTerms=null},{awaitingTerms=null;download(model)}) }
    pendingDelete?.let { model ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Remove ${model.name}?") },
            text = { Text("You can download it again later. Saved voice recordings are not removed.") },
            confirmButton = {
                TextButton(onClick = {
                    inventory.removeModel(model.id)
                    revision++
                    pendingDelete = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Keep") } },
        )
    }

    DownloadsContent(inventory.engines, inventory.components, downloadedVoices, installed,
        downloads = models.associate { it.id to (downloads[it.id] ?: DownloadUi(error = inventory.lastError(it.id))) },
        back = back, download = {model->if(com.nekospeak.tts.data.PhononTerms.allowed(deviceContext,model.id))download(model) else awaitingTerms=model}, remove = { pendingDelete = it }, cancel = { jobs[it]?.cancel() },
        removeVoice = { inventory.removeVoice(it); revision++ },initialQuery=initialQuery,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadsContent(
    engines: List<ModelInfo>, components: List<ModelInfo>, downloadedVoices: List<VoiceInfo>,
    installed: Map<String, Boolean>, downloads: Map<String, DownloadUi>, back: () -> Unit,
    download: (ModelInfo) -> Unit, remove: (ModelInfo) -> Unit, cancel: (String) -> Unit, removeVoice: (String) -> Unit,initialQuery:String="",
) {
    var query by rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }
    val term = query.trim()
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val context = LocalContext.current
    val reverb = "Reverb-TTS · 16 presets · German, English, Spanish, French, Italian, Polish, Portuguese".contains(term, true) || REVERB_PRESETS.any { it.contains(term, true) }
    val sections = listOf(
        Triple("Speech engines", "These generate audio. Choose an installed engine in Settings, then a voice in Voices.", engines),
        Triple("Pronunciation & language", "Optional text preparation, not voices or speech engines. Misaki and eSpeak-ng are already built in.", components),
    ).map { (title, description, models) ->
        Triple(title, description, models.filter { title.contains(term, true) || it.name.contains(term, true) || it.description.contains(term, true) || it.id.contains(term, true) })
    }
    val piperMatches = "Piper voices".contains(term, ignoreCase = true)
    val bundledMatches = "Amy (English, US)".contains(term, ignoreCase = true)
    val voices = downloadedVoices.filter { piperMatches || it.name.contains(term, true) || it.id.contains(term, true) || it.languageName.contains(term, true) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Downloads") },
            navigationIcon = {
                IconButton(
                    onClick = back,
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            },
        )
    }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "search") {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    label = { Text("Search downloads") }, modifier = Modifier.fillMaxWidth(),
                    trailingIcon = if (query.isEmpty()) null else { { TextButton(onClick = { query = "" }) { Text("Clear") } } },
                )
            }
            if (!reverb && sections.all { it.third.isEmpty() } && voices.isEmpty() && !piperMatches && !bundledMatches) {
                item { Text("No matching downloads. Try a model, voice or language name.") }
            }
            for ((title, description, models) in sections) {
                if (models.isEmpty()) continue
                item(key = title) {
                    Column(Modifier.padding(top = 12.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(title, style = MaterialTheme.typography.titleLarge)
                        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(models, key = { it.id }) { model ->
                    val state = downloads[model.id] ?: DownloadUi()
                    val phonon = model.id == com.nekospeak.tts.data.PhononImport.ID
                    if (model.id.startsWith("mithi_")) {
                        val repo = when(model.id) { "mithi_flash" -> "mithi-v2-flash"; "mithi_edge" -> "mithi-v1-edge"; else -> "mithi-tiny" }
                        TextButton(onClick = { uriHandler.openUri("https://huggingface.co/Oomni/$repo") }) { Text("Publisher model and license") }
                    }
                    if(model.id=="supertonic") TextButton(onClick={uriHandler.openUri("https://huggingface.co/Supertone/supertonic-3")}){Text("Supertonic 3 · publisher, model and OpenRAIL license")}
                    if (phonon || model.id==com.nekospeak.tts.data.PhononLibrary.MULTI) TextButton(onClick = { uriHandler.openUri(com.nekospeak.tts.data.PhononImport.LICENSE) }) { Text("Read the Phonon license · CC BY-NC 4.0") }
                    ModelCard(
                        bundled = ModelRepository.isBundled(model.id),
                        actionLabel = if (phonon) "Download" else null,
                        available = (!phonon || com.nekospeak.tts.data.PhononImport.supported(context)) && (model.id != "reverb_q8" || (android.os.Build.VERSION.SDK_INT >= 28 && java.io.File(context.applicationInfo.nativeLibraryDir,"libreverb_render.so").canExecute())),
                        title = model.name,
                        description = model.description,
                        isInstalled = installed[model.id] == true,
                        isDownloading = state.running,
                        progress = state.file?.let { file -> file.totalBytes?.let { file.bytes.toFloat() / it } } ?: 0f,
                        file = state.file,
                        stopped = state.stopped,
                        status = state.error.orEmpty(),
                        onDownload = { download(model) },
                        onDelete = { remove(model) },
                        onCancel = { cancel(model.id) },
                    )
                }
            }
            if (reverb) item(key = "reverb-reference") {
                OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
                    Text("Reverb-TTS · formats and licenses", style = MaterialTheme.typography.titleMedium)
                    Text("The downloadable Q8 GGUF uses the dedicated ARM64 audio.cpp Reverb engine. The separate 1.22 GB ONNX transformer export is linked for reference; it still needs the tokenizer, sampler and Higgs decoder.")
                    TextButton(onClick = { uriHandler.openUri("https://huggingface.co/melser/Reverb-TTS-onnx") }) { Text("Transformer ONNX export") }
                    TextButton(onClick = { uriHandler.openUri("https://huggingface.co/JRufer/Reverb-TTS-GGUF") }) { Text("Self-contained audio.cpp GGUF") }
                    var expanded by rememberSaveable { mutableStateOf(false) }
                    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide presets" else "Show 16 upstream presets") }
                    if (expanded) Text(REVERB_PRESETS.joinToString(" · "))
                    TextButton(onClick = { uriHandler.openUri("https://huggingface.co/software-mansion/Reverb-TTS/tree/d0dd065f2a7147ba6509007409200c802fe720b3") }) { Text("Browse published voices and license") }
                } }
            }
            if (piperMatches || bundledMatches || voices.isNotEmpty()) item {
                Text("Piper voices", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
                Text("Amy (English, US) is included. Add more from the Voices tab.", style = MaterialTheme.typography.bodyMedium)
            }
            items(voices, key = { "piper-${it.id}" }) { voice ->
                PiperVoiceCard(voice.name, voice.id, voice.languageName, voice.sizeBytes) {
                    removeVoice(voice.id)
                }
            }
        }
    }
}

@Composable
internal fun LeaveDownloadsDialog(onStay: () -> Unit, onLeave: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text("Stop downloads and leave?") },
        text = { Text("Downloads started on this screen stop when you leave. You can start them again later.") },
        confirmButton = { TextButton(onClick = onLeave) { Text("Stop and leave") } },
        dismissButton = { TextButton(onClick = onStay) { Text("Keep downloading") } },
    )
}

/** Plain card: long descriptions/errors wrap independently of the action row. */
@Composable
fun ModelCard(
    title: String,
    description: String,
    isInstalled: Boolean,
    isDownloading: Boolean,
    progress: Float,
    status: String,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit = {},
    file: ModelFileProgress? = null,
    stopped: Boolean = false,
    bundled: Boolean = false,
    actionLabel: String? = null,
    available: Boolean = true,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            if (isDownloading) {
                val fraction = progress.coerceIn(0f, 1f)
                if (file?.totalBytes != null || (file == null && fraction > 0f)) {
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (file != null) {
                    Text("File ${file.fileNumber} of ${file.fileCount}: ${file.fileName}")
                    if (file.attempt > 1) Text("Retry attempt ${file.attempt}")
                }
                val total = file?.totalBytes
                val label = when {
                    total != null -> "${(fraction * 100).toInt()}% of file · ${formatFileSize(file.bytes)} of ${formatFileSize(total)}"
                    file != null -> "${formatFileSize(file.bytes)} · total size unknown"
                    fraction == 0f -> "Preparing download…"
                    else -> "Downloading ${(fraction * 100).toInt()}%"
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = onCancel) { Text("Cancel") }
                }
            } else if (isInstalled) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("Ready offline", Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
                    if (bundled) Text("Bundled") else IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Remove $title") }
                }
            } else {
                if (stopped) Text("Stopped. Completed files are kept; partial files resume if the server supports it.")
                FilledTonalButton(onClick = onDownload, enabled = available, modifier = Modifier.align(Alignment.End)) {
                    Icon(Icons.Default.KeyboardArrowDown, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (!available) "Requires ARM64" else if (actionLabel != null) actionLabel else if (stopped) "Continue download" else if (status.isBlank()) "Download" else "Retry")
                }
            }
        }
    }
}

@Composable
fun PiperVoiceCard(
    voiceName: String,
    voiceId: String,
    language: String,
    sizeBytes: Long,
    onDelete: () -> Unit,
) {
    var confirming by rememberSaveable(voiceId) { mutableStateOf(false) }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Remove $voiceName?") },
            text = { Text("This voice will no longer be available offline. You can download it again from Voices.") },
            confirmButton = { TextButton(onClick = { confirming = false; onDelete() }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Keep") } },
        )
    }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(voiceName, style = MaterialTheme.typography.titleMedium)
                Text("$language · ${formatFileSize(sizeBytes)}", style = MaterialTheme.typography.bodyMedium)
                Text(voiceId, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { confirming = true }) { Icon(Icons.Default.Delete, "Remove $voiceName") }
        }
    }
}

private fun formatFileSize(bytes: Long): String =
    when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> "${bytes / (1024 * 1024)} MB"
    }
