package com.nekospeak.tts.ui.screens

import androidx.compose.ui.platform.testTag

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.nekospeak.tts.data.DistributionModels
import com.nekospeak.tts.data.PhononImport
import com.nekospeak.tts.data.PhononLibrary
import com.nekospeak.tts.data.PrefsManager
import com.nekospeak.tts.ui.components.VoiceCard
import com.nekospeak.tts.ui.viewmodel.Voice
import com.nekospeak.tts.ui.viewmodel.VoicesViewModel
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoicesScreen(
    navController: NavController,
    viewModel: VoicesViewModel = viewModel(),
    pendingVoiceCloneData: Pair<String, String>? = null,
    onVoiceCloneHandled: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { PrefsManager.forApp(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Test Speech State
    val previewModel = uiState.model ?: prefs.currentModel
    var testText by remember(previewModel) { mutableStateOf(com.nekospeak.tts.data.IndicSamples.byLanguage[previewModel.removePrefix("indic_tiny_")] ?: "Hello, I am NekoSpeak.") }
    var tts: TextToSpeech? by remember { mutableStateOf(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var ttsInitFailed by remember { mutableStateOf(false) }
    var showLanguageModal by remember { mutableStateOf(false) }
    var showRegionModal by remember { mutableStateOf(false) }
    var showGenderModal by remember { mutableStateOf(false) }
    var showQualityModal by remember { mutableStateOf(false) }

    // Voice cloning state
    var showCustomVoices by remember { mutableStateOf(false) }
    var nativeClone by remember { mutableStateOf<String?>(null) }
    var showCloneOptionsSheet by remember { mutableStateOf(false) }
    var showVoiceNameDialog by remember { mutableStateOf(false) }
    var voiceClonePath by remember { mutableStateOf<String?>(null) }
    var voiceCloneName by remember { mutableStateOf("") }
    DisposableEffect(context) {
        var active = true
        val client =
            TextToSpeech(context, { status ->
                if (active) {
                    ttsReady = status == TextToSpeech.SUCCESS
                    ttsInitFailed = status != TextToSpeech.SUCCESS
                }
            }, context.packageName)
        tts = client
        onDispose {
            active = false
            ttsReady = false
            tts = null
            com.nekospeak.tts.audio.NekoTtsPreviewSpeaker.dispose(client)
            client.stop()
            client.shutdown()
        }
    }

    LaunchedEffect(ttsInitFailed) {
        if (ttsInitFailed) snackbarHostState.showSnackbar("Could not connect to NekoSpeak's speech service. Reopen Voices to retry.")
    }
    // Loading a catalog is read-only. Only a user selection may change speech preferences.
    LaunchedEffect(uiState.selectedVoiceId) {
        uiState.selectedVoiceId?.let { testText = viewModel.getSampleTextForVoice(it) }
    }

    // Handle pending voice clone from VoiceRecorderScreen
    LaunchedEffect(pendingVoiceCloneData) {
        pendingVoiceCloneData?.let { (id, name) ->
            viewModel.cloneVoice(id, name)
            onVoiceCloneHandled()
        }
    }

    LaunchedEffect(uiState.cloneErrorMessage) {
        val message = uiState.cloneErrorMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearCloneError()
        }
    }

    LaunchedEffect(uiState.cloneNotice) {
        uiState.cloneNotice?.let { notice ->
            val saved = uiState.newPocketVoice
            if(snackbarHostState.showSnackbar(notice,actionLabel="Use voice",withDismissAction=true,duration=SnackbarDuration.Long)==SnackbarResult.ActionPerformed && saved!=null){
                prefs.selectModel("pocket_v1");prefs.currentVoice=saved;viewModel.clearFilters();viewModel.loadVoices()
            }
            viewModel.clearCloneNotice()
        }
    }
    var deleteTarget by remember { mutableStateOf<Voice?>(null) }
    deleteTarget?.let { target -> AlertDialog(
        onDismissRequest = { deleteTarget = null }, title = { Text("Delete ${target.name}?") },
        text = { Text("This deletes the app’s saved copy and any language variants of this voice. Your original recording is not deleted. This cannot be undone.") },
        confirmButton = { TextButton(onClick = { viewModel.deleteClonedVoice(target); deleteTarget = null }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
    ) }

    // File picker for audio upload
    val audioPickerLauncher =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts
                .GetContent(),
        ) { uri ->
            uri?.let {
                voiceClonePath = it.toString()
                showVoiceNameDialog = true
            }
        }

    Scaffold(
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Voices", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "${uiState.filteredVoices.size} shown · ${uiState.filteredVoices.count { it.downloadState == com.nekospeak.tts.data.DownloadState.Downloaded }} ready",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                },
            )
        },
        bottomBar = {
            // Test Speech Bar
            Surface(
                tonalElevation = 8.dp,
                shadowElevation = 8.dp,
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                            .navigationBarsPadding()
                            .imePadding(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = testText,
                        onValueChange = { testText = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Type to speak...") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledIconButton(
                        enabled = ttsReady && testText.isNotBlank() &&
                            (!DistributionModels.offlineOnly || uiState.selectedVoiceId != null),
                        onClick = {
                            val voiceId = uiState.selectedVoiceId ?: prefs.currentVoice
                            // QUEUE_FLUSH replaces current speech without destroying the
                            // initialized client and racing its asynchronous reconnection.
                            // Route the preview through the user-selected audio stream
                            // (adapted from sriharshaguthikonda/NekoSpeak; issue #19)
                            val speakResult =
                                com.nekospeak.tts.audio.NekoTtsPreviewSpeaker.speak(
                                    context = context,
                                    prefs = prefs,
                                    tts = tts,
                                    text = testText,
                                    voiceId = voiceId,
                                    modelId = previewModel.takeIf { it == PhononImport.ID || it == PhononLibrary.MULTI },
                                    onFinished = { success ->
                                        if (!success) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    if (DistributionModels.offlineOnly) "Could not play this bundled voice."
                                                    else "Speech synthesis failed. Check that this engine is downloaded.",
                                                )
                                            }
                                        }
                                    },
                                )

                            if (speakResult == TextToSpeech.ERROR) {
                                scope.launch {
                                    snackbarHostState.showSnackbar("Unable to play preview speech")
                                }
                            }
                        },
                    ) {
                        Icon(Icons.Default.PlayArrow, "Speak")
                    }
                }
            }
        },
    ) { paddingValues ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
        ) {
            if (uiState.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (!DistributionModels.offlineOnly) {
                FilledTonalButton(onClick={showCustomVoices=true},modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp).testTag("create-custom-voice")) {
                    Icon(Icons.Default.Add,contentDescription=null);Spacer(Modifier.width(8.dp));Text("Create or import a voice")
                }
            }
            TextButton(onClick = { navController.navigate(com.nekospeak.tts.ui.navigation.Screen.ReaderOverrides.route) },modifier=Modifier.padding(horizontal=12.dp)) { Text("Read aloud · Voices by language") }

            // Search Bar
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Search voices...") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                            Icon(Icons.Default.Clear, null)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
            )

            // Filters Row
            Row(
                modifier =
                    Modifier
                        .horizontalScroll(androidx.compose.foundation.rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Region Filter
                FilterChip(
                    selected = uiState.selectedRegion != null,
                    onClick = { showRegionModal = true },
                    label = { Text(uiState.selectedRegion ?: "Region") },
                    trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null, modifier = Modifier.size(16.dp)) },
                )

                // Language Filter
                FilterChip(
                    selected = uiState.selectedLanguage != null,
                    onClick = { showLanguageModal = true },
                    label = { Text(uiState.selectedLanguage ?: "Language") },
                    trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null, modifier = Modifier.size(16.dp)) },
                )

                // Gender Filter
                FilterChip(
                    selected = uiState.selectedGender != null,
                    onClick = { showGenderModal = true },
                    label = { Text(uiState.selectedGender ?: "Gender") },
                    trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null, modifier = Modifier.size(16.dp)) },
                )

                // Quality Filter (Piper only)
                if (uiState.availableQualities.isNotEmpty()) {
                    FilterChip(
                        selected = uiState.selectedQuality != null,
                        onClick = { showQualityModal = true },
                        label = { Text(uiState.selectedQuality ?: "Quality") },
                        trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null, modifier = Modifier.size(16.dp)) },
                    )
                }

                // Clear
                if (uiState.selectedRegion != null || uiState.selectedLanguage != null || uiState.selectedGender != null ||
                    uiState.selectedQuality != null
                ) {
                    IconButton(onClick = { viewModel.clearFilters() }) {
                        Icon(Icons.Default.Clear, "Clear filters")
                    }
                }
            }

            // Processing Status Banner - shows when encoding voices
            uiState.processingStatus?.let { status ->
                Card(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    colors =
                        CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        ),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            if (DistributionModels.offlineOnly && !uiState.isLoading && uiState.selectedVoiceId == null) {
                Text("Voice bank unavailable. Reinstall the app from F-Droid.", modifier = Modifier.padding(16.dp))
            } else if (uiState.filteredVoices.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No voices found", style = MaterialTheme.typography.titleMedium)
                        Text("Try adjusting your filters", style = MaterialTheme.typography.bodyMedium)
                        Button(
                            onClick = { viewModel.clearFilters() },
                            modifier = Modifier.padding(top = 16.dp),
                        ) {
                            Text("Clear Filters")
                        }
                    }
                }
            } else {
                // Voice List
                LazyColumn(
                    modifier = Modifier.testTag("voice-catalog"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 100.dp), // Extra bottom padding for TestBar
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(uiState.filteredVoices) { voice ->
                        com.nekospeak.tts.ui.components.VoiceCard(
                            voice = voice,
                            isSelected = voice.id == uiState.selectedVoiceId,
                            onVoiceSelected = { viewModel.selectVoice(voice.id) },
                            onDownload = {
                                if (voice.metadata != null || (voice.id.startsWith("celebrity_") &&
                                    com.nekospeak.tts.data.ModelRepository.isInstalled(context, "pocket_v1")))
                                    viewModel.downloadVoice(voice)
                                else navController.navigate(com.nekospeak.tts.ui.navigation.Screen.ModelManager.route)
                            },
                            onDelete =
                                if (voice.isCloned) {
                                    { deleteTarget = voice }
                                } else {
                                    null
                                },
                        )
                    }
                }
            }
        }

        if (showLanguageModal) {
            ModalBottomSheet(
                onDismissRequest = { showLanguageModal = false },
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 32.dp),
                ) {
                    Text(
                        "Select Language",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(16.dp),
                    )
                    HorizontalDivider()
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.selectLanguage(null)
                                            showLanguageModal = false
                                        }.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = uiState.selectedLanguage == null,
                                    onClick = {
                                        viewModel.selectLanguage(null)
                                        showLanguageModal = false
                                    },
                                )
                                Text("All Languages", style = MaterialTheme.typography.bodyLarge)
                            }
                        }

                        items(uiState.availableLanguages) { lang ->
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.selectLanguage(lang)
                                            showLanguageModal = false
                                        }.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = uiState.selectedLanguage == lang,
                                    onClick = {
                                        viewModel.selectLanguage(lang)
                                        showLanguageModal = false
                                    },
                                )
                                Text(lang, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }
        }

        if (showRegionModal) {
            ModalBottomSheet(onDismissRequest = { showRegionModal = false }) {
                Column(modifier = Modifier.padding(bottom = 32.dp)) {
                    Text("Select Region", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
                    HorizontalDivider()
                    uiState.availableRegions.forEach { region ->
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.selectRegion(region)
                                        showRegionModal = false
                                    }.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(region)
                        }
                    }
                    Button(onClick = {
                        viewModel.selectRegion(null)
                        showRegionModal = false
                    }, modifier = Modifier.padding(16.dp).fillMaxWidth()) { Text("Clear Region") }
                }
            }
        }

        if (showGenderModal) {
            ModalBottomSheet(onDismissRequest = { showGenderModal = false }) {
                Column(modifier = Modifier.padding(bottom = 32.dp)) {
                    Text("Select Gender", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
                    HorizontalDivider()
                    listOf("Male", "Female", "Neutral").forEach { gender ->
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.selectGender(gender)
                                        showGenderModal = false
                                    }.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(gender)
                        }
                    }
                    Button(onClick = {
                        viewModel.selectGender(null)
                        showGenderModal = false
                    }, modifier = Modifier.padding(16.dp).fillMaxWidth()) { Text("Clear Gender") }
                }
            }
        }

        if (showQualityModal) {
            ModalBottomSheet(onDismissRequest = { showQualityModal = false }) {
                Column(modifier = Modifier.padding(bottom = 32.dp)) {
                    Text("Select Quality", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
                    HorizontalDivider()
                    uiState.availableQualities.forEach { quality ->
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.selectQuality(quality)
                                        showQualityModal = false
                                    }.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(quality.replaceFirstChar { it.uppercaseChar() })
                        }
                    }
                    Button(onClick = {
                        viewModel.selectQuality(null)
                        showQualityModal = false
                    }, modifier = Modifier.padding(16.dp).fillMaxWidth()) { Text("Clear Quality") }
                }
            }
        }

        if(showCustomVoices) CustomVoiceChooser(onClose={showCustomVoices=false},onChoose={model->
            showCustomVoices=false
            if(model=="pocket_v1")showCloneOptionsSheet=true else nativeClone=model
        },onDownload={model->showCustomVoices=false;navController.navigate(com.nekospeak.tts.ui.navigation.Screen.ModelManager.route+"?filter="+android.net.Uri.encode(model))})
        nativeClone?.let { model -> key(model) { com.nekospeak.tts.ui.screens.settings.NativeCloneDialog(model,onClose={nativeClone=null},onSelect={ id ->
            prefs.selectModel(model);prefs.currentVoice=id;viewModel.clearFilters();viewModel.loadVoices();scope.launch{snackbarHostState.showSnackbar("Voice saved and selected. Tap Speak to try it.")}
        }) } }
        // Voice Cloning Options Sheet
        if (showCloneOptionsSheet) {
            ModalBottomSheet(onDismissRequest = { showCloneOptionsSheet = false }) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 32.dp),
                ) {
                    Text(
                        "Clone with Pocket TTS",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(16.dp),
                    )
                    HorizontalDivider()

                    Text("English · No transcript needed. Use a recording you have permission to clone.",modifier=Modifier.padding(horizontal=16.dp),style=MaterialTheme.typography.bodyMedium)
                    // Record option
                    ListItem(
                        headlineContent = { Text("Record a sample") },
                        supportingContent = { Text("Record 5–10 seconds of clear speech") },
                        leadingContent = { Icon(Icons.Default.PlayArrow, null) },
                        modifier =
                            Modifier.clickable {
                                showCloneOptionsSheet = false
                                navController.navigate(com.nekospeak.tts.ui.navigation.Screen.VoiceRecorder.route)
                            },
                    )

                    // Upload option
                    ListItem(
                        headlineContent = { Text("Import WAV file") },
                        supportingContent = { Text("Select a WAV file (up to 64 MiB)") },
                        leadingContent = { Icon(Icons.Default.Create, null) },
                        modifier =
                            Modifier.clickable {
                                showCloneOptionsSheet = false
                                audioPickerLauncher.launch("audio/*") // Some providers use audio/x-wav; validate the header on import.
                            },
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }

        // NOTE: Transcript dialog removed - transcripts don't improve voice cloning
        // Voice embeddings come purely from mimi_encoder(audio), no text involved

        // Voice Name Dialog (step 2 for file upload, or direct from recording)
        if (showVoiceNameDialog && voiceClonePath != null) {
            AlertDialog(
                onDismissRequest = {
                    showVoiceNameDialog = false
                    voiceClonePath = null
                    voiceCloneName = ""
                },
                title = { Text("Name Your Voice") },
                text = {
                    Column {
                        Text(
                            "Give your cloned voice a name so you can find it later.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedTextField(
                            value = voiceCloneName,
                            onValueChange = { voiceCloneName = it },
                            label = { Text("Voice Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.importClone(android.net.Uri.parse(voiceClonePath!!), voiceCloneName)
                            showVoiceNameDialog = false
                            voiceClonePath = null
                            voiceCloneName = ""
                        },
                        enabled = voiceCloneName.isNotBlank(),
                    ) {
                        Text("Clone Voice")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showVoiceNameDialog = false
                            voiceClonePath = null
                            voiceCloneName = ""
                        },
                    ) {
                        Text("Cancel")
                    }
                },
            )
        }
    }
}
