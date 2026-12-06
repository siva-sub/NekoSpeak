package com.nekospeak.tts.ui.screens

import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavController
import com.nekospeak.tts.data.*
import com.nekospeak.tts.ui.navigation.Screen
import com.nekospeak.tts.ui.screens.onboarding.*
import java.util.Locale
import kotlinx.coroutines.launch

private fun languageName(code: String): String {
    val locale = Locale.forLanguageTag(code)
    val local = locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
    val translated =
        locale.getDisplayLanguage(Locale.getDefault()).replaceFirstChar {
            it.titlecase(Locale.getDefault())
        }
    return if (local.equals(translated, true)) local else "$local · $translated"
}

@Composable
private fun ChooseLanguage(current: String, codes: List<String>, choose: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Reading language: ${languageName(current)}")
    }
    if (open) {
        var search by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Choose reading language") },
            text = {
                Column {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Find a language") },
                    )
                    val matches = codes.filter { code ->
                        listOf(
                                code,
                                languageName(code),
                                Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH),
                            )
                            .any { it.contains(search.trim(), true) }
                    }
                    if (matches.isEmpty())
                        Text("No matching language", modifier = Modifier.padding(vertical = 16.dp))
                    LazyColumn(Modifier.heightIn(max = 320.dp).selectableGroup()) {
                        items(matches, key = { it }) { code ->
                            ChoiceRow(languageName(code), null, code == current) {
                                choose(code)
                                open = false
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun ChoiceRow(title: String, detail: String?, chosen: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected = chosen, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = chosen, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (detail != null)
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
        }
    }
}

private fun setupTitle(id: String) =
    if (id == EngineSelection.BUNDLED_PIPER) "Piper · Amy (US English)"
    else ModelRepository.models.firstOrNull { it.id == id }?.name ?: id

private fun sizeNote(id: String): String? {
    val bytes = ModelRepository.downloadBytes(id) ?: return null
    val size = "${bytes / 1_000_000} MB"
    return if (id == "reverb_q8") "$size · slow on CPU" else size
}

@Composable
internal fun OnboardingScreen(
    navController: NavController,
    downloads: StarterDownloads = LocalStarterDownloads,
    openAndroidSettings: (android.content.Context) -> Boolean = ::openTtsSettings,
) {
    val context = LocalContext.current
    val prefs = remember(context) { PrefsManager.forApp(context) }
    val scope = rememberCoroutineScope()
    val fallback =
        if (prefs.isOnboardingComplete) ReaderVoices.voiceIdToLocale(prefs.currentVoice).language
        else context.resources.configuration.locales[0].language
    var language by rememberSaveable {
        mutableStateOf(fallback.takeIf { it in SetupLanguages.codes } ?: "en")
    }
    val choices =
        remember(language) {
            SetupLanguages.choices(language)
                .sortedBy { if (downloads.installed(context, it.modelId)) 0 else 1 }
                .filter {
                    it.modelId != "reverb_q8" ||
                        (android.os.Build.VERSION.SDK_INT >= 28 &&
                            java.io
                                .File(
                                    context.applicationInfo.nativeLibraryDir,
                                    "libreverb_render.so",
                                )
                                .canExecute())
                }
                .filter { it.modelId != PhononImport.ID || PhononImport.supported(context) }
        }
    var selected by
        rememberSaveable(language) {
            mutableStateOf(
                choices
                    .firstOrNull {
                        prefs.isOnboardingComplete &&
                            it.modelId == prefs.currentModel &&
                            language == fallback
                    }
                    ?.modelId ?: choices.firstOrNull()?.modelId.orEmpty(),
            )
        }
    val choice = choices.firstOrNull { it.modelId == selected }
    val recommended = choices.firstOrNull()?.modelId
    var inv by remember { mutableIntStateOf(0) }
    val voices =
        remember(language, selected, inv) {
            starterVoices(context, selected)
                .map {
                    if (selected == "supertonic")
                        it.copy(id = SupertonicLocales.voice(it.id, language))
                    else it
                }
                .filter { v ->
                    ReaderVoices.voiceIdToLocale(v.id).language == language
                }
        }
    var pickedVoice by
        rememberSaveable(language, selected) {
            mutableStateOf(
                prefs.currentVoice.takeIf { id ->
                    prefs.isOnboardingComplete &&
                        selected == prefs.currentModel &&
                        voices.any { it.id == id }
                }
                    ?: choice?.voiceId?.takeIf { id -> voices.any { it.id == id } }
                    ?: voices.firstOrNull()?.id.orEmpty(),
            )
        }
    val voice =
        pickedVoice.takeIf { id -> voices.any { it.id == id } }
            ?: choice?.voiceId?.takeIf { id -> voices.any { it.id == id } }
            ?: voices.firstOrNull()?.id.orEmpty()
    var page by rememberSaveable { mutableIntStateOf(0) }
    var expanded by rememberSaveable(language) { mutableStateOf(false) }
    var rev by remember { mutableIntStateOf(0) }
    var settingsError by remember { mutableStateOf(false) }
    var isDefault by remember { mutableStateOf(false) }
    val active = remember { mutableStateMapOf<String, ModelFileProgress?>() }
    val errors = remember { mutableStateMapOf<String, String>() }
    val installed =
        remember(selected, inv) { choice != null && downloads.installed(context, selected) }
    LifecycleResumeEffect(Unit) {
        inv++
        isDefault =
            Settings.Secure.getString(context.contentResolver, "tts_default_synth") ==
                context.packageName
        onPauseOrDispose {}
    }
    BackHandler(enabled = page > 0) { page-- }
    val ready = voices.any { it.id == voice }
    val transferring = selected in active
    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(
            "NekoSpeak   ·   ${page+1} of 3",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(progress = { (page + 1) / 3f }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(18.dp))
        Text(
            listOf("What language do you read?", "Choose your voice", "Ready to read")[page],
            style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            when (page) {
                0 -> "Choose a language to see voices that can read it offline."
                1 -> "${languageName(language)} · ${setupTitle(selected)}"
                else ->
                    "${languageName(language)} · ${voices.firstOrNull { it.id==voice }?.name.orEmpty()}"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        key(page) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (page) {
                    0 -> {
                        ChooseLanguage(language, SetupLanguages.codes) {
                            if (it != language) {
                                rev++
                                language = it
                            }
                        }
                        if (choice == null)
                            Text(
                                "No starter voice for this language on this device. Choose another language.",
                            )
                        else {
                            Text("Speech model", style = MaterialTheme.typography.titleMedium)
                            OutlinedCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.selectableGroup()) {
                                    for (item in
                                        if (expanded) choices
                                        else choices.filter { it.modelId == selected }) {
                                        val id = item.modelId
                                        val available =
                                            remember(inv, id) { downloads.installed(context, id) }
                                        ChoiceRow(
                                            setupTitle(id),
                                            listOfNotNull(
                                                    if (id == recommended && (!DistributionModels.offlineOnly || available)) "Recommended" else null,
                                                    if (available) "Ready offline"
                                                    else if (DistributionModels.offlineOnly) "Voice bank unavailable. Reinstall the app from F-Droid."
                                                    else
                                                        sizeNote(id)?.let { "Download · $it" }
                                                            ?: "Download",
                                                )
                                                .joinToString("  ·  "),
                                            id == selected,
                                        ) {
                                            if (selected != id) {
                                                rev++
                                                selected = id
                                            }
                                        }
                                    }
                                    if (choices.size > 1)
                                        TextButton(onClick = { expanded = !expanded }) {
                                            Text(
                                                if (expanded) "Show selected model"
                                                else "Other models for this language",
                                            )
                                        }
                                }
                            }
                            if (!installed && selected in setOf(PhononImport.ID, PhononLibrary.MULTI, "reverb_q8"))
                                Text(
                                    ModelRepository.models.first { it.id == selected }.description,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                        }
                    }
                    1 -> {
                        if (voices.isEmpty())
                            Text(
                                "No voice available for ${languageName(language)}. Go back and choose another language.",
                            )
                        Column(Modifier.selectableGroup()) {
                            voices.forEach { v ->
                                ChoiceRow(
                                    v.name,
                                    v.gender.takeIf { it.isNotBlank() },
                                    voice == v.id,
                                ) {
                                    pickedVoice = v.id
                                }
                            }
                        }
                    }
                    else -> {
                        Text(
                            "These settings are optional. You can change them later.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    "Read in other apps",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    if (isDefault) "NekoSpeak is your preferred engine."
                                    else
                                        "Choose NekoSpeak in Android’s text-to-speech settings to use it in compatible readers.",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                TextButton(
                                    onClick = {
                                        if (ready && downloads.installed(context, selected)) {
                                            prefs.completeOnboarding(selected, voice)
                                            settingsError = !openAndroidSettings(context)
                                            if (!settingsError)
                                                navController.navigate(Screen.Voices.route) {
                                                    popUpTo(Screen.Onboarding.route) {
                                                        inclusive = true
                                                    }
                                                }
                                        }
                                    },
                                ) {
                                    Text("Finish & open Android settings")
                                }
                                if (settingsError)
                                    Text(
                                        "Voice saved. Open Settings → Text-to-speech to choose your system engine.",
                                    )
                            }
                        }
                        BackgroundReadingHelp()
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        errors[selected]
            ?.takeIf { page == 0 }
            ?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (page == 0 && transferring) {
            val f = active[selected]
            Text(
                f?.let { "Downloading file ${it.fileNumber} of ${it.fileCount}" }
                    ?: "Preparing download…",
            )
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        var showTerms by remember { mutableStateOf(false) }
        if(showTerms) com.nekospeak.tts.ui.screens.settings.PhononTermsDialog(selected,{showTerms=false},{showTerms=false})
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (page > 0) TextButton(onClick = { page-- }) { Text("Back") }
            else Spacer(Modifier.width(1.dp))
            Button(
                enabled = choice != null && (!DistributionModels.offlineOnly || installed) &&
                    (page != 0 || !transferring) && (page == 0 || ready),
                onClick = {
                    if(!com.nekospeak.tts.data.PhononTerms.allowed(context,selected)){showTerms=true;return@Button}
                    when {
                        page == 0 && !installed -> {
                            val id = selected
                            val revision = rev
                            if (id in active) return@Button
                            active[id] = null
                            errors.remove(id)
                            scope.launch {
                                try {
                                    val err = downloads.transfer(context, id) { active[id] = it }
                                    inv++
                                    if (err != null) errors[id] = err
                                    else if (revision == rev && selected == id && page == 0)
                                        page = 1
                                } finally {
                                    active.remove(id)
                                }
                            }
                        }
                        page < 2 -> page++
                        downloads.installed(context, selected) && ready -> {
                            prefs.completeOnboarding(selected, voice)
                            navController.navigate(Screen.Voices.route) {
                                popUpTo(Screen.Onboarding.route) { inclusive = true }
                            }
                        }
                        else -> {
                            inv++
                            page = 0
                        }
                    }
                },
            ) {
                Text(
                    when {
                        page == 2 -> "Finish setup"
                        page == 0 && !installed && !DistributionModels.offlineOnly ->
                            if (selected in errors) "Retry download" else "Download & continue"
                        else -> "Continue"
                    },
                )
            }
        }
    }
}
