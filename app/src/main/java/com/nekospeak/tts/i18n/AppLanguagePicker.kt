package com.nekospeak.tts.i18n

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun AppLanguagePicker() {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(Localizer.selection) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text("App language", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Localizer.SYSTEM to "System",
                Localizer.RUSSIAN to "Русский",
                Localizer.ENGLISH to "English",
            ).forEach { (value, label) ->
                FilterChip(
                    selected = selected == value,
                    onClick = {
                        selected = value
                        Localizer.setLanguage(context, value)
                    },
                    label = { Text(label) },
                )
            }
        }
    }
}
