package com.nekospeak.tts.ui.screens

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nekospeak.tts.audio.NekoTtsPreviewSpeaker
import com.nekospeak.tts.data.*
import java.util.Locale
import com.nekospeak.tts.i18n.Text

@Composable
internal fun ReaderVoiceComparison(
    lang: String,
    banks: List<ReaderBank>,
    initial: ReaderVoiceChoice?,
    select: (ReaderVoiceChoice) -> Unit,
    dismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = remember { PrefsManager.forApp(ctx) }
    val reader = remember { ReaderPreferences(ctx) }
    val references = remember {
        (listOf(ReaderVoiceChoice(prefs.currentModel, prefs.currentVoice)) +
                reader.languages().mapNotNull(reader::preferred))
            .distinct()
    }
    var reference by remember { mutableStateOf(references.first()) }
    var candidate by remember { mutableStateOf(initial) }
    var filter by remember { mutableStateOf("All") }
    var referenceMenu by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var client by remember { mutableStateOf<TextToSpeech?>(null) }
    var message by remember { mutableStateOf("") }
    DisposableEffect(ctx) {
        val tts = TextToSpeech(ctx, { ready = it == TextToSpeech.SUCCESS }, ctx.packageName)
        client = tts
        onDispose {
            NekoTtsPreviewSpeaker.dispose(tts)
            tts.stop()
            tts.shutdown()
        }
    }
    fun label(v: ReaderVoiceChoice): String {
        val language = ReaderVoices.voiceIdToLocale(v.voice).displayLanguage
        return "$language · ${readerVoiceName(ctx,v.model,v.voice)}"
    }
    fun audition(v: ReaderVoiceChoice) {
        val code = ReaderVoices.voiceIdToLocale(v.voice).language
        val sample =
            com.nekospeak.tts.GetSampleText.sampleFor(code)
                ?: Locale.forLanguageTag(code).getDisplayLanguage(Locale.forLanguageTag(code))
        val result =
            NekoTtsPreviewSpeaker.speak(ctx, prefs, client, sample, v.voice, v.model) { ok ->
                if (!ok) message = "Could not play this installed voice."
            }
        message =
            if (result == TextToSpeech.SUCCESS) "Playing ${label(v)}"
            else "Voice preview unavailable"
    }
    val matches =
        remember(reference, banks, filter) {
            banks
                .flatMap { b ->
                    ReaderVoiceAffinity.ranked(reference, b).voices.map {
                        ReaderVoiceChoice(b.model, it)
                    }
                }
                .filter { v ->
                    when (filter) {
                        "Same speaker" -> ReaderVoiceAffinity.same(reference, v)
                        "Voice type" ->
                            ReaderVoiceAffinity.gender(reference)?.let {
                                it == ReaderVoiceAffinity.gender(v)
                            } == true
                        else -> true
                    }
                }
        }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Match and compare voices") },
        text = {
            Column {
                Text(
                    "Compare a target with your main voice or a saved language voice. Voice type uses catalog traits, not an acoustic score.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Box {
                    TextButton(onClick = { referenceMenu = true }) {
                        Text("Reference: ${label(reference)}")
                    }
                    DropdownMenu(referenceMenu, { referenceMenu = false }) {
                        references.forEach { v ->
                            DropdownMenuItem(
                                text = { Text(label(v)) },
                                onClick = {
                                    reference = v
                                    referenceMenu = false
                                },
                            )
                        }
                    }
                }
                Row {
                    listOf("All", "Same speaker", "Voice type").forEach { key ->
                        FilterChip(
                            selected = filter == key,
                            onClick = { filter = key },
                            label = { Text(key) },
                        )
                    }
                }
                if (matches.isEmpty())
                    Text("No matching installed voice. Try All or another reference.")
                LazyColumn(Modifier.heightIn(max = 180.dp)) {
                    items(matches, key = { it.model + "|" + it.voice }) { v ->
                        TextButton(onClick = { candidate = v }) {
                            Text(
                                (if (candidate == v) "✓ " else "") +
                                    "${modelName(v.model)} · ${label(v)}",
                            )
                        }
                    }
                }
                TextButton(enabled = ready, onClick = { audition(reference) }) {
                    Text("Hear reference")
                }
                TextButton(
                    enabled = ready && candidate != null,
                    onClick = { candidate?.let(::audition) },
                ) {
                    Text("Hear candidate")
                }
                if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = candidate in matches, onClick = { candidate?.let(select) }) {
                Text("Use this candidate")
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Close") } },
    )
}
