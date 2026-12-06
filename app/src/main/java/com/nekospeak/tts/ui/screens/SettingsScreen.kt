package com.nekospeak.tts.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavController
import com.nekospeak.tts.data.DistributionModels
import com.nekospeak.tts.data.ModelRepository
import com.nekospeak.tts.data.SpeechModelDefaults
import com.nekospeak.tts.data.SpeechModelIdentity
import com.nekospeak.tts.data.hasPreviewSpeed
import com.nekospeak.tts.data.hasThreadSetting
import com.nekospeak.tts.data.hasTokenBuffer
import com.nekospeak.tts.support.SupportReportManager
import com.nekospeak.tts.support.SupportShareHelper
import com.nekospeak.tts.ui.navigation.Screen
import com.nekospeak.tts.ui.screens.settings.*
import com.nekospeak.tts.ui.selectMainTab
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastReport by remember { mutableStateOf<File?>(SupportReportManager.latestReport(context)) }
    var generatingReport by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
            )
        },
    ) { paddingValues ->
        Column(
            modifier =
                Modifier.fillMaxSize().padding(paddingValues).verticalScroll(rememberScrollState()),
        ) {
            val prefs = remember {
                com.nekospeak.tts.data.PrefsManager.forApp(context)
            }
            var currentModel by remember { mutableStateOf(prefs.currentModel) }
            var awaitingModel by remember { mutableStateOf<String?>(null) }
            var savedVoice by remember { mutableStateOf(prefs.currentVoice) }
            var choices by remember { mutableStateOf(emptyList<EngineChoice>()) }
            LifecycleResumeEffect(context) {
                currentModel = prefs.currentModel
                savedVoice = prefs.currentVoice
                val load = if (DistributionModels.offlineOnly) null else scope.launch {
                    choices =
                        withContext(Dispatchers.IO) {
                            ModelRepository.speechModels.map {
                                EngineChoice(
                                    it.id,
                                    it.name,
                                    it.description,
                                    ModelRepository.isInstalled(context, it.id),
                                )
                            } +
                                EngineChoice(
                                    "piper",
                                    "Piper (ONNX)",
                                    "Bundled Amy voice available offline",
                                    true,
                                )
                        }
                }
                onPauseOrDispose { load?.cancel() }
            }
            awaitingModel?.let { id -> com.nekospeak.tts.ui.screens.settings.PhononTermsDialog(id,{awaitingModel=null},{savedVoice=prefs.selectModel(id);currentModel=id;awaitingModel=null}) }
            if(!com.nekospeak.tts.data.PhononTerms.allowed(context,currentModel)) Button(onClick={awaitingModel=currentModel}){Text("Review Phonon terms to enable playback")}
            val family = SpeechModelIdentity.from(currentModel)
            var advanced by rememberSaveable { mutableStateOf(false) }

            SettingsSection(title = "Speech engine") {
                SettingsItem(
                    title = "Set up a reading language",
                    subtitle = if (DistributionModels.offlineOnly) "Choose a language and bundled voice" else "Choose a language, model and voice together",
                    onClick = { navController.navigate(Screen.Onboarding.route) },
                )
                if (DistributionModels.offlineOnly) {
                    SettingsItem(
                        title = "Choose a bundled voice",
                        subtitle = "Paradee · ${readerVoiceName(context, currentModel, savedVoice)}",
                        onClick = { navController.selectMainTab(Screen.Voices) },
                    )
                    return@SettingsSection
                }
                val piper = currentModel.startsWith("piper")
                val voiceName =
                    remember(currentModel, savedVoice) {
                        readerVoiceName(context, currentModel, savedVoice)
                    }
                val voiceLabel =
                    if (SpeechModelDefaults.acceptsVoice(currentModel, savedVoice))
                        "Voice: $voiceName"
                    else "Saved voice: $voiceName · choose a voice for this engine"
                if (
                    currentModel in listOf("reverb_q8", "phonon_40m_en","phonon_multi_onnx") &&
                        choices.any { it.id == currentModel && it.installed }
                )
                    key(currentModel) {
                        NativeCloneControls(currentModel, savedVoice) { id ->
                            prefs.currentVoice = id
                            savedVoice = id
                        }
                    }
                SpeechSelection(
                    choices,
                    if (piper) "piper" else currentModel,
                    voiceLabel,
                    onChoose = { choice ->
                        val target =
                            if (choice.id == "piper") {
                                if (piper) currentModel else prefs.lastPiperModel()
                            } else choice.id
                        if(!com.nekospeak.tts.data.PhononTerms.allowed(context,target)) awaitingModel=target else {savedVoice = prefs.selectModel(target);currentModel=target}
                    },
                    onVoices = { navController.selectMainTab(Screen.Voices) },
                    onDownloads = { navController.navigate(Screen.ModelManager.route) },
                )
            }

            HorizontalDivider()

            if (family.hasPreviewSpeed) {
                SettingsSection(title = "Preview speaking speed") {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        SpeakingSpeed(currentModel, prefs)
                    }
                }
            }
            SettingsSection(title = "Preview audio") {
                SettingsItem(
                    title = "Audio Output",
                    subtitle = "Choose audio stream and speaker routing for previews",
                    icon = Icons.Default.Settings,
                    onClick = {
                        navController.navigate(com.nekospeak.tts.ui.navigation.Screen.Audio.route)
                    },
                )
            }
            HorizontalDivider()
            SettingsSection(title = "Appearance") {
                Column {
                    var appTheme by remember { mutableStateOf(prefs.appTheme) }
                    var darkMode by remember { mutableStateOf(prefs.darkMode) }

                    // Determine dark mode state for preview
                    val isDarkPreview =
                        when (darkMode) {
                            "FOLLOW_SYSTEM" -> androidx.compose.foundation.isSystemInDarkTheme()
                            "LIGHT" -> false
                            else -> true
                        }
                    val isPureDark = darkMode == "PURE_DARK"

                    // Theme color picker with mini preview cards
                    com.nekospeak.tts.ui.theme.ThemePicker(
                        selectedTheme = appTheme,
                        isDarkMode = isDarkPreview,
                        isPureDark = isPureDark,
                        onThemeSelected = { theme ->
                            appTheme = theme
                            prefs.appTheme = theme
                        },
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Dark mode picker
                    com.nekospeak.tts.ui.theme.DarkModePicker(
                        selectedMode = darkMode,
                        onModeSelected = { mode ->
                            darkMode = mode
                            prefs.darkMode = mode
                        },
                    )
                }
            }
            HorizontalDivider()
            if (family.hasThreadSetting) {
                SettingsItem(
                    title = "Advanced speech controls",
                    subtitle = if (advanced) "Hide tuning options" else "Show tuning options",
                    onClick = { advanced = !advanced },
                )
                if (advanced)
                    key(currentModel) {
                        Column(
                            Modifier.padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CpuThreads(prefs, kitten = family == SpeechModelIdentity.Kitten2)
                            if (family.hasTokenBuffer) TokenBuffer(currentModel, prefs)
                            if (family == SpeechModelIdentity.Pocket) PocketControls(prefs)
                            if (family == SpeechModelIdentity.Kokoro) {
                                KokoroGeneration(prefs)
                                if (
                                    com.nekospeak.tts.data.KokoroVoiceCatalog.inferLanguageTag(
                                        savedVoice,
                                    ) == "vi-vn"
                                )
                                    VietnameseDialect(prefs)
                            }
                            if (family == SpeechModelIdentity.Supertonic) SupertonicSteps(prefs)
                        }
                    }
                HorizontalDivider()
            }
            SettingsSection(title = "Read aloud") {
                ReadAloudOptions { navController.navigate(Screen.ReaderOverrides.route) }
                BackgroundReadingHelp()
            }

            HorizontalDivider()

            SettingsSection(title = "Help & diagnostics") {
                ListItem(
                    headlineContent = { Text("NekoSpeak TTS") },
                    supportingContent = {
                        Text("Version ${com.nekospeak.tts.BuildConfig.VERSION_NAME}")
                    },
                )

                SettingsItem(
                    title =
                        if (generatingReport) "Generating Support Report..."
                        else "Generate Support Report",
                    subtitle = "Creates a zip with diagnostics and recent app logs",
                    icon = Icons.Default.Info,
                    onClick = {
                        if (generatingReport) {
                            return@SettingsItem
                        }

                        generatingReport = true
                        scope.launch {
                            try {
                                val report =
                                    withContext(Dispatchers.IO) {
                                        SupportReportManager.createReport(context)
                                    }
                                lastReport = report
                                snackbarHostState.showSnackbar(
                                    "Support report ready: ${report.name}",
                                )
                            } catch (t: Throwable) {
                                snackbarHostState.showSnackbar("Failed to generate support report")
                            } finally {
                                generatingReport = false
                            }
                        }
                    },
                )

                SettingsItem(
                    title = "Share Support Report",
                    subtitle = "Share the latest report zip",
                    icon = Icons.Default.Info,
                    onClick = {
                        val report = lastReport ?: SupportReportManager.latestReport(context)
                        if (report == null || !report.exists()) {
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    "No support report yet. Generate one first.",
                                )
                            }
                            return@SettingsItem
                        }

                        lastReport = report
                        try {
                            SupportShareHelper.shareReport(context, report)
                        } catch (t: Throwable) {
                            scope.launch {
                                snackbarHostState.showSnackbar("Unable to share support report")
                            }
                        }
                    },
                )

                SettingsItem(
                    title = "File Bug on GitHub",
                    subtitle = "Opens prefilled bug template with metadata",
                    icon = Icons.Default.Info,
                    onClick = {
                        val reportName =
                            (lastReport ?: SupportReportManager.latestReport(context))?.name
                        try {
                            SupportShareHelper.openIssue(context, reportName)
                        } catch (t: Throwable) {
                            scope.launch {
                                snackbarHostState.showSnackbar("Unable to open GitHub bug form")
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
fun SettingsSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        content()
    }
}

@Composable
fun SettingsItem(
    title: String,
    subtitle: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent =
            icon?.let {
                { Icon(imageVector = it, contentDescription = null) }
            },
        modifier = Modifier.clickable { onClick() },
    )
}
