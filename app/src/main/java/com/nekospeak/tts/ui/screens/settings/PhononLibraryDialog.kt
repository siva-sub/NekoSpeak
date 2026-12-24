package com.nekospeak.tts.ui.screens.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nekospeak.tts.data.PhononLibrary
import kotlinx.coroutines.*
import com.nekospeak.tts.i18n.Text

@Composable
internal fun PhononLibraryDialog(
    multi: Boolean = false,
    onClose: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
    val choices = remember(multi) { PhononLibrary.entries.filter { multi || it.language == "en" } }
    val installed by
        produceState<Set<String>>(emptySet()) {
            value =
                withContext(Dispatchers.IO) {
                    choices
                        .filter { PhononLibrary.installed(context, it, multi) }
                        .map { it.id }
                        .toSet()
                }
        }
    AlertDialog(
        onDismissRequest = { if (downloading == null) onClose() },
        title = { Text("Phonon voice library") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (multi)
                        "102 Gradium voices in five languages. Five starter voices are included. Extra voices are 250 KiB each and work offline after download."
                    else
                        "37 English voices from Gradium. Download only the ones you want (250 KiB each). Saved voices work offline.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    query,
                    { query = it },
                    label = { Text("Search name, language or region") },
                    singleLine = true,
                )
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                val rows = choices.filter {
                    it.name.contains(query.trim(), true) || it.group.contains(query.trim(), true)
                }
                if (rows.isEmpty()) Text("No matching voices")
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
                    items(rows, key = { it.id }) { row ->
                        ListItem(
                            headlineContent = { Text(row.name) },
                            supportingContent = { Text(row.group) },
                            trailingContent = {
                                TextButton(
                                    enabled = downloading == null,
                                    onClick = {
                                        downloading = row.id
                                        error = ""
                                        scope.launch {
                                            try {
                                                val id =
                                                    withContext(Dispatchers.IO) {
                                                        PhononLibrary.acquire(context, row, multi)
                                                    }
                                                onSelect(id)
                                                onClose()
                                            } catch (cancel: CancellationException) {
                                                throw cancel
                                            } catch (e: Exception) {
                                                error =
                                                    "Could not add ${row.name}. Check the connection and try again."
                                            } finally {
                                                downloading = null
                                            }
                                        }
                                    },
                                ) {
                                    Text(
                                        when {
                                            downloading == row.id -> "Adding…"
                                            row.id in installed -> "Use"
                                            else -> "Get & use"
                                        },
                                    )
                                }
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(enabled = downloading == null, onClick = onClose) { Text("Back") }
        },
    )
}
