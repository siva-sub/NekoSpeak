package com.nekospeak.tts.ui.screens.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekospeak.tts.i18n.Text

internal data class EngineChoice(val id: String, val name: String, val description: String, val installed: Boolean)

@Composable
internal fun SpeechSelection(choices: List<EngineChoice>, selected: String, voiceLabel: String,
    onChoose: (EngineChoice) -> Unit, onVoices: () -> Unit, onDownloads: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(voiceLabel, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onVoices) { Text("Choose voice") }
        Column(Modifier.selectableGroup()) {
            choices.forEach { choice ->
                val active = selected == choice.id
                Row(Modifier.fillMaxWidth().selectable(selected = active, role = Role.RadioButton,
                    onClick = { if (choice.installed) onChoose(choice) else onDownloads() }).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = active, onClick = null, modifier = Modifier.padding(end = 12.dp))
                    Column {
                        Text(choice.name, fontWeight = FontWeight.Bold)
                        Text(when { choice.installed -> choice.description; active -> "Selection pending download";
                            else -> "Download required" }, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        OutlinedButton(onClick = onDownloads, modifier = Modifier.fillMaxWidth()) { Text("Manage Models & Downloads") }
    }
}
