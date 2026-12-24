package com.nekospeak.tts.ui.screens.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nekospeak.tts.data.*
import kotlinx.coroutines.*
import com.nekospeak.tts.i18n.Text

@Composable
internal fun NativeCloneControls(model: String, voice: String, onSelect: (String) -> Unit) {
    var show by remember { mutableStateOf(false) }
    FilledTonalButton(onClick = { show = true }) {
        Text(
            if (model == NativeCloneVoices.REVERB) "Clone a Reverb voice"
            else "Choose a Phonon voice",
        )
    }
    if (show) NativeCloneDialog(model, onClose = { show = false }, onSelect = onSelect)
    val c = LocalContext.current
    var deleting by remember(model, voice) { mutableStateOf(false) }
    var removalFailed by remember(model, voice) { mutableStateOf(false) }
    if (removalFailed) Text("Could not remove this voice. Please retry.")
    if (
        (if (model == PhononLibrary.MULTI) PhononLibrary.customName(c, voice)
        else NativeCloneVoices.name(c, model, voice)) != null
    )
        TextButton(onClick = { deleting = true }) { Text("Remove this custom voice") }
    if (deleting)
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Remove this custom voice?") },
            text = {
                Text(
                    "Removes the local reference and its language variants. Your original file is unchanged.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        removalFailed = !NativeCloneVoices.removeSaved(c, model, voice)
                        if (!removalFailed) onSelect(PrefsManager.forApp(c).currentVoice)
                        deleting = false
                    },
                ) {
                    Text("Remove")
                }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
        )
}

@Composable
internal fun NativeCloneDialog(model: String, onClose: () -> Unit, onSelect: (String) -> Unit) {
    val termsContext = LocalContext.current
    var allowed by remember(model) { mutableStateOf(PhononTerms.allowed(termsContext, model)) }
    if (!allowed) {
        PhononTermsDialog(model, onClose, { allowed = true })
        return
    }
    val multi = model == PhononLibrary.MULTI
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val reverb = model == NativeCloneVoices.REVERB
    var method by remember(model) { mutableStateOf(if (reverb) "record" else "choose") }
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var uri by remember { mutableStateOf<android.net.Uri?>(null) }
    var consent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<java.io.File?>(null) }
    DisposableEffect(draft) {
        val file = draft
        onDispose { file?.delete() }
    }
    val prompt = "The river runs beside the garden. I like the sound of the water."
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
            if (picked != null) {
                draft = null
                uri = picked
            }
        }
    if (recording)
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { recording = false },
            properties =
                androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            com.nekospeak.tts.ui.screens.VoiceRecorderScreen(
                onBack = { recording = false },
                prompt = prompt,
            ) { id, _ ->
                val file =
                    com.nekospeak.tts.engine.pocket
                        .CloneDrafts(java.io.File(c.cacheDir, "clone_drafts"))
                        .claim(id)
                draft = file
                uri = file?.let(android.net.Uri::fromFile)
                text = prompt
            }
        }
    var library by remember { mutableStateOf(false) }
    if (library)
        PhononLibraryDialog(
            multi = multi,
            onClose = { library = false },
            onSelect = { id ->
                onSelect(id)
                onClose()
            },
        )
    if (library || recording) return
    if (method == "choose") {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text(if (multi) "Phonon multilingual voices" else "Phonon English voices") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Choose a Gradium preset or use a previously saved voice.")
                    OutlinedButton(onClick = { library = true }) {
                        Text(if (multi) "Browse 102 Gradium voices" else "Browse 37 Gradium voices")
                    }
                    if (!multi)
                        OutlinedButton(onClick = { method = "file" }) {
                            Text("Import a .safetensors voice")
                        }
                }
            },
            confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = {
            Text(
                if (reverb) "Clone locally with Reverb"
                else "Import a Gradium voice",
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    if (reverb)
                        "Record here or choose a 3–10 second mono 16-bit PCM WAV. Before saving, check the transcript matches exactly what was said."
                    else
                        "Choose a compatible English Gradium .safetensors voice. No file is uploaded.",
                )
                Text(
                    if (reverb) "1. Add a voice sample"
                    else "1. Choose your Gradium voice file",
                    style = MaterialTheme.typography.titleSmall,
                )
                if (reverb)
                    Button(onClick = { recording = true }, enabled = !busy) {
                        Text("Record a sample")
                    }
                OutlinedButton(onClick = { pick.launch(arrayOf("*/*")) }, enabled = !busy) {
                    Text(
                        if (uri != null) "Choose a different file"
                        else if (reverb) "Choose a WAV file"
                        else "Choose .safetensors file",
                    )
                }
                if (uri != null)
                    Text(
                        if (draft != null) "Recording ready" else "File selected",
                        style = MaterialTheme.typography.labelMedium,
                    )
                Text("2. Name your voice", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    name,
                    { name = it.take(80) },
                    singleLine = true,
                    label = { Text("Voice name") },
                )
                if (reverb)
                    OutlinedTextField(
                        text,
                        { text = it.take(1000) },
                        label = { Text("Exact reference transcript") },
                    )
                if (reverb)
                    Text(
                        "Edit the transcript if you said something different.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                Row {
                    Checkbox(consent, { consent = it })
                    Text("I have the speaker’s permission to use this voice.")
                }
                if (message.isNotEmpty()) Text(message)
            }
        },
        confirmButton = {
            TextButton(
                enabled =
                    !busy &&
                        consent &&
                        uri != null &&
                        name.isNotBlank() &&
                        (!reverb || text.isNotBlank()),
                onClick = {
                    val source = uri!!
                    scope.launch {
                        busy = true
                        try {
                            val id =
                                withContext(Dispatchers.IO) {
                                    NativeCloneVoices.add(c, model, source, name, text)
                                }
                            onSelect(id)
                            onClose()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            message = e.localizedMessage ?: "Import failed"
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                Text(
                    if (busy) "Saving…" else "Save and use",
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { onClose() }) { Text("Cancel") }
        },
    )
}
