package com.nekospeak.tts.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nekospeak.tts.data.*
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun modelName(id: String) =
    ModelRepository.speechModels.firstOrNull { it.id == id }?.name ?: id.removePrefix("piper_")

internal fun readerVoiceName(context: android.content.Context, model: String, id: String): String =
    when {
        model==com.nekospeak.tts.data.PhononLibrary.MULTI -> com.nekospeak.tts.data.PhononLibrary.customName(context,id) ?: com.nekospeak.tts.data.PhononLibrary.entry(id)?.name ?: id
        (model == "reverb_q8" || model == "phonon_40m_en") ->
            com.nekospeak.tts.data.NativeCloneVoices.name(context, model, id)
                ?: VoiceDefinitions.getVoicesForModel(model).firstOrNull { it.id == id }?.name
                ?: id
        model == "kokoro_v1.0" ->
            com.nekospeak.tts.data.KokoroVoiceCatalog.toVoiceDefinition(id).name
        model == "pocket_v1" && id.startsWith("cloned_") ->
            com.nekospeak.tts.data.PocketCloneFiles.displayName(context.filesDir, id)
                ?: "Custom voice"
        else ->
            VoiceDefinitions.getVoicesForModel(model)
                .firstOrNull { it.id == id.substringBefore('@') }
                ?.name ?: id
    }

private fun languageName(code: String) = Locale.forLanguageTag(code).displayLanguage

@Composable
internal fun ReaderOverridesScreen(onBack: () -> Unit, onModels: (String?) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember(ctx) { ReaderPreferences(ctx) }
    val current = remember(ctx) { PrefsManager.forApp(ctx) }
    val banks by
        produceState<List<ReaderBank>?>(null, ctx) {
            value =
                withContext(Dispatchers.IO) {
                    ReaderModelInventory(ctx)
                        .banks(current.currentModel, null, emptyList())
                        .filter { it.voices.isNotEmpty() }
                        .toList()
                }
        }
    var language by rememberSaveable { mutableStateOf<String?>(null) }
    var model by rememberSaveable { mutableStateOf<String?>(null) }
    var voice by rememberSaveable { mutableStateOf<String?>(null) }
    var dialog by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var auto by remember { mutableStateOf(prefs.automatic) }
    val codes =
        remember(banks, revision) {
            (prefs.languages() +
                    SetupLanguages.codes +
                    banks
                        .orEmpty()
                        .flatMap { it.voices }
                        .map { ReaderVoices.voiceIdToLocale(it).language })
                .distinct()
                .sortedBy(::languageName)
        }
    val lang = language
    val compatible =
        remember(banks, lang) {
            banks
                .orEmpty()
                .map { b ->
                    ReaderBank(
                        b.model,
                        b.voices.filter { ReaderVoices.voiceIdToLocale(it).language == lang },
                    )
                }
                .filter { it.voices.isNotEmpty() }
        }
    val saved = remember(lang, revision) { lang?.let(prefs::preferred) }
    val enabled = remember(lang, revision) { lang?.let(prefs::enabled) == true }
    fun chooseLang(code: String) {
        language = code
        model = null
        voice = null
        editing = false
        dialog = ""
        query = ""
    }
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextButton(onClick = onBack) { Text("Back") }
        Text("Voices by language", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Automatic is recommended. Override one reading language without changing your main voice or other languages.",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (!auto) {
            Text("Automatic language matching is off. Saved overrides are inactive.")
            TextButton(
                onClick = {
                    prefs.automatic = true
                    auto = true
                },
            ) {
                Text("Enable language matching")
            }
        }
        if (banks == null) {
            LinearProgressIndicator()
            return@Column
        }
        OutlinedButton(
            onClick = {
                dialog = "language"
                query = ""
            },
        ) {
            Text(lang?.let { "Language: ${languageName(it)}" } ?: "Choose language")
        }
        if (lang == null) {
            Text("Saved overrides", style = MaterialTheme.typography.titleMedium)
            val configured = remember(revision) { prefs.languages() }
            if (configured.isEmpty()) Text("None. All languages use the recommendation.")
            LazyColumn {
                items(configured) { code ->
                    TextButton(onClick = { chooseLang(code) }) {
                        Text(
                            "${languageName(code)} · ${if(prefs.enabled(code)) "Enabled" else "Paused"}",
                        )
                    }
                }
            }
            return@Column
        }
        val rec =
            BlindReaderPolicy.choices(
                    lang,
                    null,
                    null,
                    current.currentVoice,
                    compatible.asSequence(),
                ) {
                    ReaderVoices.voiceIdToLocale(it).language
                }
                .firstOrNull()
        val recLabel =
            rec?.let { "${modelName(it.model)} · ${readerVoiceName(ctx,it.model,it.voice)}" }
                ?: if (prefs.basicFallback) "Basic offline voice if supported"
                else "No matching neural voice installed"
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Recommendation: $recLabel", style = MaterialTheme.typography.bodyMedium) }
            if (saved != null)
                item {
                    Text(
                        "Saved: ${modelName(saved.model)} · ${readerVoiceName(ctx,saved.model,saved.voice)}",
                    )
                    val available = compatible.any {
                        it.model == saved.model && saved.voice in it.voices
                    }
                    if (!available) Text("Not installed — using the recommendation.")
                    Row {
                        TextButton(
                            onClick = {
                                prefs.setEnabled(lang, !enabled)
                                revision++
                            },
                        ) {
                            Text(if (enabled) "Pause override" else "Enable override")
                        }
                        TextButton(
                            onClick = {
                                prefs.forget(lang)
                                revision++
                                editing = false
                            },
                        ) {
                            Text("Reset to automatic")
                        }
                    }
                }
            if (!editing)
                item {
                    if (compatible.isNotEmpty())
                        Button(
                            onClick = {
                                val initial =
                                    saved?.takeIf { p ->
                                        compatible.any {
                                            it.model == p.model && p.voice in it.voices
                                        }
                                    } ?: rec
                                model = initial?.model
                                voice = initial?.voice
                                editing = true
                            },
                        ) {
                            Text(
                                if (saved == null) "Override recommendation"
                                else "Change model or voice",
                            )
                        }
                }
            if (editing) {
                item {
                    TextButton(onClick = { dialog = "compare" }) {
                        Text("Match and compare voices")
                    }
                }
                item {
                    OutlinedButton(onClick = { dialog = "model" }) {
                        Text("Model: ${model?.let(::modelName) ?: "Choose model"}")
                    }
                }
                item {
                    OutlinedButton(onClick = { dialog = "voice" }, enabled = model != null) {
                        Text(
                            "Voice: ${voice?.let { readerVoiceName(ctx,model.orEmpty(),it) } ?: "Choose voice"}",
                        )
                    }
                }
                item {
                    Button(
                        enabled = compatible.any { it.model == model && voice in it.voices },
                        onClick = {
                            prefs.remember(model!!, voice!!)
                            revision++
                            editing = false
                        },
                    ) {
                        Text("Save and enable override")
                    }
                    TextButton(onClick = { editing = false }) { Text("Cancel changes") }
                }
            }
            item {
                Text(
                    "Only installed models and voices appear here.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (DistributionModels.offlineOnly) return@item
                if (compatible.isEmpty()) {
                    Text(
                        "For a more natural voice, install a neural model for ${languageName(lang)}.",
                    )
                    val suggested =
                        SetupLanguages.choices(lang)
                            .map { it.modelId }
                            .distinct()
                            .firstOrNull { id -> ModelRepository.speechModels.any { it.id == id } }
                    if (suggested != null)
                        OutlinedButton(onClick = { onModels(suggested) }) {
                            Text("View ${modelName(suggested)} download")
                        }
                }
                TextButton(onClick = { onModels(null) }) { Text("Manage installed models") }
            }
        }
    }
    if (dialog == "compare" && lang != null) {
        ReaderVoiceComparison(
            lang,
            compatible,
            if (model != null && voice != null) ReaderVoiceChoice(model!!, voice!!) else null,
            { c ->
                model = c.model
                voice = c.voice
                dialog = ""
            },
            { dialog = "" },
        )
    } else if (dialog.isNotEmpty()) {
        val options =
            when (dialog) {
                "language" ->
                    codes
                        .map { it to languageName(it) }
                        .filter { it.second.contains(query, true) || it.first.equals(query, true) }
                "model" -> compatible.map { it.model to modelName(it.model) }
                else ->
                    compatible
                        .firstOrNull { it.model == model }
                        ?.voices
                        .orEmpty()
                        .map { it to readerVoiceName(ctx, model.orEmpty(), it) }
            }
        AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("Choose $dialog") },
            text = {
                Column {
                    if (dialog == "language")
                        OutlinedTextField(
                            query,
                            { query = it },
                            label = { Text("Find language") },
                            singleLine = true,
                        )
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(options, key = { it.first }) { (id, label) ->
                            Text(
                                label,
                                Modifier.fillMaxWidth()
                                    .clickable {
                                        when (dialog) {
                                            "language" -> chooseLang(id)
                                            "model" -> {
                                                model = id
                                                voice =
                                                    compatible
                                                        .first { it.model == id }
                                                        .voices
                                                        .first()
                                            }
                                            "voice" -> voice = id
                                        }
                                        dialog = ""
                                    }
                                    .padding(12.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = "" }) { Text("Close") } },
        )
    }
}
