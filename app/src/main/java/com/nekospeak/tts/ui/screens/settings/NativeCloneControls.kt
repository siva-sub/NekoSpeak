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

@Composable
internal fun NativeCloneControls(model: String, voice: String, onSelect: (String) -> Unit) {
    var show by remember { mutableStateOf(false) }
    FilledTonalButton(onClick = { show = true }) {
        Text(
            if (model == NativeCloneVoices.REVERB) "Clone a Reverb voice"
            else "Create or choose a Phonon voice",
        )
    }
    if (show) NativeCloneDialog(model, onClose = { show = false }, onSelect = onSelect)
    val c = LocalContext.current
    var deleting by remember { mutableStateOf(false) }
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
                        if (model == PhononLibrary.MULTI) PhononLibrary.removeCustom(c, voice)
                        else NativeCloneVoices.remove(c, model, voice)
                        onSelect(SpeechModelDefaults.voice(model))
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
    val enroll = !reverb && method == "record"
    var lang by remember { mutableStateOf("en") }
    var selectLanguage by remember { mutableStateOf(false) }
    var installed by remember { mutableStateOf(PhononEncoderPack.ready(c)) }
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
    val prompt =
        if (!enroll) "The river runs beside the garden. I like the sound of the water."
        else
            when (lang) {
                "es" ->
                    "El sábado por la mañana abrí la ventana y oí el timbre de una bicicleta. Una vecina me saludó desde la acera y me preguntó si iba al mercado. Caminamos juntos, hablando de la lluvia, del olor a pan recién hecho y de las pequeñas flores amarillas que habían aparecido junto a la puerta del jardín.\n\nAl llegar vimos que el puesto de fruta todavía estaba cerrado. Mientras esperábamos, mi vecina me contó que había aprendido a hacer pan con su abuelo. ¿Qué era lo más difícil? Según ella, tener paciencia y dejar la masa en paz. Cuando por fin abrió el puesto, elegimos unas peras maduras y volvimos a casa por el camino largo."
                "fr" ->
                    "Samedi matin, j’ai ouvert la fenêtre et entendu la sonnette d’un vélo dans la rue. Une voisine m’a fait signe et m’a demandé si j’allais au marché. En chemin, nous avons parlé de la pluie, de l’odeur du pain frais et des petites fleurs jaunes qui avaient poussé près du jardin.\n\nAu marché, le marchand de fruits n’avait pas encore ouvert. En attendant, ma voisine m’a raconté comment son grand-père lui avait appris à faire du pain. Quel était le secret ? D’après elle, il fallait surtout de la patience et savoir laisser la pâte tranquille. Nous avons finalement choisi quelques poires mûres et pris le chemin du retour en passant par la rivière."
                "de" ->
                    "Am Samstagmorgen öffnete ich das Fenster und hörte eine Fahrradklingel auf der anderen Straßenseite. Eine Nachbarin winkte mir zu und fragte, ob ich auch zum Markt wollte. Unterwegs sprachen wir über den Regen, den Duft von frischem Brot und die kleinen gelben Blumen, die über Nacht neben dem Gartentor aufgeblüht waren.\n\nAuf dem Markt war der Obststand noch geschlossen. Während wir warteten, erzählte mir meine Nachbarin, wie sie von ihrem Großvater das Brotbacken gelernt hatte. Was war daran am schwierigsten? Sie lachte: Man brauche Geduld und müsse den Teig einfach ruhen lassen. Schließlich kauften wir ein paar reife Birnen und gingen am Fluss entlang nach Hause."
                "pt" ->
                    "No sábado de manhã, abri a janela e ouvi a campainha de uma bicicleta na rua. Uma vizinha acenou e perguntou se eu ia ao mercado. Fomos juntos, conversando sobre a chuva, o cheiro de pão fresco e as pequenas flores amarelas que tinham aparecido durante a noite ao lado do portão do jardim.\n\nQuando chegámos, a banca de fruta ainda estava fechada. Enquanto esperávamos, a minha vizinha contou como tinha aprendido a fazer pão com o avô. Qual era a parte mais difícil? Ela sorriu e disse que era preciso ter paciência e deixar a massa descansar. Por fim, escolhemos algumas peras maduras e voltámos para casa pelo caminho junto ao rio."
                else ->
                    "On Saturday morning, I opened the window and heard a bicycle bell across the street. A neighbor waved and asked if I was heading to the market. We walked together, talking about the rain, the smell of fresh bread, and the little yellow flowers that had appeared overnight beside the garden gate.\n\nAt the market, the fruit stall was still closed. While we waited, my neighbor told me how her grandfather had taught her to bake. What was the hardest part? She laughed and said it was leaving the dough alone long enough to rise. By the time the shutters opened, the sun was out. We chose a few ripe pears and took the long way home by the river."
            }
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
                referenceHeading = if (enroll) "Phonon reference · up to 2 minutes" else null,
                durationLimitMs = if (enroll) com.nekospeak.tts.engine.phonon.PhononEnrollment.MAX_SECONDS * 1000L else 10_000L,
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
                    Text("Make a voice on this phone or choose a ready-to-use preset.")
                    Button(onClick = { method = "record" }) { Text("Create from a recording") }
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
    if (enroll && !installed) {
        PhoneEncoderDownload(onClose = { method = "choose" }, onReady = { installed = true })
        return
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = {
            Text(
                if (reverb) "Clone locally with Reverb"
                else if (enroll) "Create a Phonon voice" else "Import a Gradium voice",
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
                    else if (enroll)
                        "Experimental · Voice similarity varies. Record clear speech or choose a PCM WAV. Try a minute of clear speech. You can record up to two minutes, read your own words, or stop early. Speech across the recording is encoded on this phone; no transcript or upload."
                    else
                        "Choose a compatible English Gradium .safetensors voice. No file is uploaded.",
                )
                if (enroll && multi) {
                    val languages =
                        mapOf(
                            "en" to "English",
                            "fr" to "French",
                            "de" to "German",
                            "pt" to "Portuguese",
                            "es" to "Spanish",
                        )
                    Box {
                        OutlinedButton(onClick = { selectLanguage = true }) {
                            Text("Voice language: ${languages[lang]}")
                        }
                        DropdownMenu(selectLanguage, { selectLanguage = false }) {
                            languages.forEach { (key, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        lang = key
                                        selectLanguage = false
                                    },
                                )
                            }
                        }
                    }
                }
                Text(
                    if (reverb || enroll) "1. Add a voice sample"
                    else "1. Choose your Gradium voice file",
                    style = MaterialTheme.typography.titleSmall,
                )
                if (reverb || enroll)
                    Button(onClick = { recording = true }, enabled = !busy) {
                        Text("Record a sample")
                    }
                OutlinedButton(onClick = { pick.launch(arrayOf("*/*")) }, enabled = !busy) {
                    Text(
                        if (uri != null) "Choose a different file"
                        else if (reverb || enroll) "Choose a WAV file"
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
                                    if (enroll)
                                        com.nekospeak.tts.engine.phonon.PhononEnrollment.encode(
                                            c,
                                            source,
                                            name.trim(),
                                            model,
                                            lang,
                                        )
                                    else NativeCloneVoices.add(c, model, source, name, text)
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
                    if (busy && enroll) "Encoding on this phone…"
                    else if (busy) "Saving…" else if (enroll) "Create and use" else "Save and use",
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { onClose() }) { Text("Cancel") }
        },
    )
}
