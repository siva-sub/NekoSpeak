package com.nekospeak.tts.ui.screens.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.nekospeak.tts.data.PrefsManager
import com.nekospeak.tts.i18n.Text

@Composable
internal fun SupertonicSteps(prefs: PrefsManager) {
    var value by remember { mutableIntStateOf(prefs.supertonicSteps) }
    Text("Supertonic denoising: " + if (value == 8) "Automatic" else "$value steps")
    Text(
        "Automatic adapts to device speed. More steps take longer.",
        style = MaterialTheme.typography.bodySmall,
    )
    Row {
        listOf(5, 8, 10, 12).forEach { n ->
            FilterChip(
                selected = value == n,
                onClick = {
                    prefs.supertonicSteps = n
                    value = n
                },
                label = { Text(if (n == 8) "Auto" else "$n") },
            )
        }
    }
}

@Composable
internal fun VietnameseDialect(prefs: PrefsManager) {
    var value by remember { mutableStateOf(prefs.vietnameseDialect) }
    Text("Vietnamese pronunciation")
    Row {
        listOf("north", "central", "south").forEach { v ->
            FilterChip(
                selected = value == v,
                onClick = {
                    prefs.vietnameseDialect = v
                    value = v
                },
                label = { Text(v.replaceFirstChar { it.uppercaseChar() }) },
            )
        }
    }
}
