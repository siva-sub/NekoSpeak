package com.nekospeak.tts.ui.screens

import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nekospeak.tts.data.*

@Composable
internal fun ReadAloudOptions(chooseLanguage: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember(ctx) { ReaderPreferences(ctx) }
    var auto by remember { mutableStateOf(prefs.automatic) }
    var smooth by remember { mutableStateOf(prefs.smooth) }
    var basic by remember { mutableStateOf(prefs.basicFallback) }
    var langs by remember { mutableStateOf(prefs.languages()) }
    var isDefault by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    LifecycleResumeEffect(ctx) {
        auto = prefs.automatic
        basic = prefs.basicFallback
        smooth = prefs.smooth
        langs = prefs.languages()
        isDefault =
            Settings.Secure.getString(ctx.contentResolver, "tts_default_synth") == ctx.packageName
        onPauseOrDispose {}
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            if (isDefault) "Android is using this NekoSpeak engine"
            else "This NekoSpeak engine is not the Android default",
            style = MaterialTheme.typography.titleSmall,
        )
        TextButton(onClick = { error = !openTtsSettings(ctx) }) {
            Text("Android text-to-speech settings")
        }
        if (error) Text("Open Text-to-speech in Android Settings.")
        ReaderToggle(
            "Match language automatically",
            "Read the selected text in its own language, even when a reader asks for English.",
            auto,
        ) {
            auto = it
            prefs.automatic = it
        }
        if (auto) {
            ReaderToggle(
                "Keep the speaker consistent",
                "Use the same multilingual preset when available, then prefer a matching catalog voice type. Your language overrides still win.",
                smooth,
            ) {
                smooth = it
                prefs.smooth = it
            }
            ReaderToggle(
                "Allow basic offline voice",
                if (DistributionModels.offlineOnly)
                    "Use a simpler voice if Paradee is unavailable for English, Spanish, French or Hindi. Other languages are not supported."
                else "If no matching neural model is ready, use a simpler voice. When off, report missing speech instead. Nothing downloads automatically.",
                basic,
            ) {
                basic = it
                prefs.basicFallback = it
            }
        } else
            Text(
                "Readers use the current model and the voice they request. No language-based switching.",
                style = MaterialTheme.typography.bodySmall,
            )
        OutlinedButton(onClick = chooseLanguage) { Text("Voices by language") }
        Text(
            "${langs.count { prefs.enabled(it) }} enabled overrides · Automatic recommendation for other languages",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun ReaderToggle(title: String, detail: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value = value, role = Role.Switch, onValueChange = change)
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = value, onCheckedChange = null)
    }
}
