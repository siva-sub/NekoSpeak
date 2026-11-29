package com.nekospeak.tts.ui.screens.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.nekospeak.tts.data.PhononEncoderPack
import kotlinx.coroutines.*

@Composable
internal fun PhoneEncoderDownload(onClose: () -> Unit, onReady: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val links = LocalUriHandler.current
    var agreed by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var done by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = {
            job?.cancel()
            onClose()
        },
        title = { Text("Download the offline voice encoder?") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "One-time download · 66.8 MB. After setup, recording, encoding and playback work offline. This experimental encoder may not preserve the speaker’s identity.",
                )
                Text(
                    "Kyutai Pocket encoder (CC BY 4.0) and NekoSpeak Phonon adapter (CC BY-NC 4.0). Noncommercial use only. Enroll only yourself or someone who explicitly agrees; no deceptive impersonation.",
                )
                TextButton(onClick = { links.openUri(PhononEncoderPack.SOURCE) }) {
                    Text("Model credits and full terms")
                }
                Row {
                    Checkbox(agreed, { agreed = it }, enabled = job == null)
                    Text("I agree to the encoder terms.")
                }
                if (job != null) {
                    LinearProgressIndicator(
                        progress = { done.toFloat() / PhononEncoderPack.BYTES },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Downloading: ${done/1000000} of 67 MB")
                }
                if (error.isNotEmpty()) Text(error)
            }
        },
        confirmButton = {
            Button(
                enabled = agreed && job == null,
                onClick = {
                    error = ""
                    done = 0
                    job = scope.launch {
                        try {
                            PhononEncoderPack.download(c) { n, _ -> done = n }
                            onReady()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.localizedMessage ?: "Download failed; try again."
                        } finally {
                            job = null
                        }
                    }
                },
            ) {
                Text("Download encoder")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    job?.cancel()
                    onClose()
                },
            ) {
                Text(if (job == null) "Not now" else "Cancel download")
            }
        },
    )
}
