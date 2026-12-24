package com.nekospeak.tts.ui.screens

import android.os.PowerManager
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.nekospeak.tts.i18n.Text

@Composable
internal fun BackgroundReadingHelp() {
    val context = LocalContext.current
    fun exempt() =
        context
            .getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true
    var unrestricted by remember { mutableStateOf(exempt()) }
    var failed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        unrestricted = exempt()
        onPauseOrDispose {}
    }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Reading with the screen off", style = MaterialTheme.typography.titleMedium)
            if (unrestricted)
                Text(
                    "NekoSpeak is already exempt from Android battery optimization.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            else {
                Text(
                    "If speech stops when you lock the screen, open App info → Battery and allow background use. On some phones this is called Unrestricted. It may use more battery.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = { failed = !openBatterySettings(context) }) {
                    Text("Review battery settings")
                }
                if (failed)
                    Text(
                        "Open Android Settings → Apps → NekoSpeak → Battery.",
                        style = MaterialTheme.typography.bodySmall,
                    )
            }
        }
    }
}
