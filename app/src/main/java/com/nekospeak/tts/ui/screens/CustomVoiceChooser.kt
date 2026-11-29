package com.nekospeak.tts.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nekospeak.tts.data.ModelRepository
import com.nekospeak.tts.data.PhononImport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class VoiceMethod(
    val id: String,
    val name: String,
    val detail: String,
    val action: String,
)

private val methods =
    listOf(
        VoiceMethod(
            "pocket_v1",
            "Pocket TTS",
            "Your voice in English. Record a short sample or choose a WAV. No transcript needed.",
            "Clone with Pocket",
        ),
        VoiceMethod(
            "reverb_q8",
            "Reverb",
            "Your voice in seven languages. Record or choose 3–10 seconds of speech and confirm the exact words.",
            "Clone with Reverb",
        ),
        VoiceMethod(
            PhononImport.ID,
            "Phonon",
            "Create an experimental voice from a recording on your phone, import a voice file, or browse 37 English presets.",
            "Create or import with Phonon",
        ),
        VoiceMethod(
            "phonon_multi_onnx",
            "Phonon Multilingual",
            "Try recording a voice offline or choose from 102 Gradium presets in five languages.",
            "Create or browse multilingual voices",
        ),
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomVoiceChooser(
    onClose: () -> Unit,
    onChoose: (String) -> Unit,
    onDownload: (String) -> Unit,
) {
    val context = LocalContext.current
    val ready by
        produceState<Set<String>?>(null, context) {
            value =
                withContext(Dispatchers.IO) {
                    methods
                        .filter { ModelRepository.isInstalled(context, it.id) }
                        .map { it.id }
                        .toSet()
                }
        }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Create or import a voice", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Use your own voice or one you have permission to use. Your samples stay on this device.",
                style = MaterialTheme.typography.bodyMedium,
            )
            methods.forEach { method ->
                val supported =
                    when (method.id) {
                        PhononImport.ID -> PhononImport.supported(context)
                        "reverb_q8" ->
                            PhononImport.supported(context) &&
                                android.os.Build.VERSION.SDK_INT >= 28
                        else -> true
                    }
                val installed = ready?.contains(method.id) == true
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(method.name, style = MaterialTheme.typography.titleMedium)
                        Text(method.detail, style = MaterialTheme.typography.bodyMedium)
                        if (!supported)
                            Text(
                                "Unavailable on this device",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        else
                            FilledTonalButton(
                                enabled = ready != null,
                                onClick = {
                                    if (installed) onChoose(method.id) else onDownload(method.id)
                                },
                            ) {
                                Text(
                                    when {
                                        ready == null -> "Checking installation…"
                                        installed -> method.action
                                        else -> "Get ${method.name} model"
                                    },
                                )
                            }
                    }
                }
            }
        }
    }
}
