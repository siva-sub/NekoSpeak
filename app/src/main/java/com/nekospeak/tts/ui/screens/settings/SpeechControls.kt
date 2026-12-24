package com.nekospeak.tts.ui.screens.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekospeak.tts.data.PrefsManager
import com.nekospeak.tts.i18n.Text

@Composable
internal fun CpuThreads(prefs: PrefsManager, kitten: Boolean = false) {
    var threads by remember { mutableFloatStateOf(prefs.cpuThreads.toFloat()) }
    // CPU Threads
    Text("CPU Threads: ${threads.toInt()}", fontWeight = FontWeight.Medium)
    Text(
        if (kitten) "Global CPU budget. Kitten uses up to ${minOf(4,Runtime.getRuntime().availableProcessors(),threads.toInt())} threads on this device after reload."
        else "Applied when the engine reloads. More threads can increase battery use.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Slider(
        value = threads,
        onValueChange = { threads = it },
        onValueChangeFinished = { prefs.cpuThreads = threads.toInt() },
        valueRange = 1f..8f,
        steps = 6,
    )

}

@Composable
internal fun TokenBuffer(currentModel: String, prefs: PrefsManager) {
    val cap = if (currentModel == "kitten_nano") 300 else 150
    // Streaming Optimization (Token Size)
    var tokenSize by remember { mutableIntStateOf(prefs.streamTokenSize) }
    val displayTokenSize = if (tokenSize == 0) "Auto" else tokenSize.coerceIn(64, cap).toString()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Stream Buffer: $displayTokenSize tokens", fontWeight = FontWeight.Medium)
            Text(
                "Lower = lower latency (faster start). Higher = more stable.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

        }
        Button(
            onClick = {
                tokenSize = 0
                prefs.streamTokenSize = 0
            },
            enabled = tokenSize != 0,
        ) {
            Text("Auto")
        }
    }

    Slider(
        value = if (tokenSize == 0) cap.toFloat() else tokenSize.coerceIn(64, cap).toFloat(),
        onValueChange = { tokenSize = it.toInt() },
        onValueChangeFinished = { prefs.streamTokenSize = tokenSize },
        valueRange = 64f..cap.toFloat(),
        steps = cap - 65,
    )

}

@Composable
internal fun SpeakingSpeed(currentModel: String, prefs: PrefsManager) {
    var speed by remember { mutableFloatStateOf(prefs.speechSpeed) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            "Speech Speed: ${String.format("%.1f", speed)}x",
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = {
                speed = 1.0f
                prefs.speechSpeed = 1.0f
            },
            enabled = speed != 1.0f,
        ) {
            Text("Reset")
        }
    }
    Slider(
        value = speed,
        onValueChange = { speed = it },
        onValueChangeFinished = { prefs.speechSpeed = speed },
        valueRange = 0.5f..2.0f,
        steps = 14, // 0.1 increments
    )
}

@Composable
internal fun PocketControls(prefs: PrefsManager) {
    var decodingMode by remember { mutableStateOf(prefs.pocketDecodingMode) }
    // Pocket-TTS specific settings
    Text("Pocket-TTS Settings", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
    Spacer(modifier = Modifier.height(8.dp))

    // Temperature
    var temperature by remember { mutableFloatStateOf(prefs.pocketTemperature) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            "Temperature: ${String.format("%.1f", temperature)}",
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = {
                temperature = 0.7f
                prefs.pocketTemperature = 0.7f
            },
            enabled = temperature != 0.7f,
        ) {
            Text("Reset")
        }
    }
    Text(
        "Lower = more deterministic. Higher = more diverse/expressive.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Slider(
        value = temperature,
        onValueChange = { temperature = it },
        onValueChangeFinished = { prefs.pocketTemperature = temperature },
        valueRange = 0.3f..1.0f,
        steps = 6,
    )

    Spacer(modifier = Modifier.height(12.dp))

    // LSD Steps
    var lsdSteps by remember { mutableIntStateOf(prefs.pocketLsdSteps) }
    val streaming = decodingMode == "streaming"
    Text("Flow Steps: ${if (streaming) minOf(lsdSteps, 3) else lsdSteps}", fontWeight = FontWeight.Medium)
    Text(
        if (streaming) "Streaming uses at most three steps." else "More steps take longer. Default: 10.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(vertical = 8.dp),
    ) {
        (if (streaming) listOf(1, 5) else listOf(1, 5, 10)).forEach { steps ->
            val isSelected = if (streaming) minOf(lsdSteps, 3) == minOf(steps, 3) else lsdSteps == steps
            Button(
                onClick = {
                    lsdSteps = steps
                    prefs.pocketLsdSteps = steps
                },
                colors =
                    if (isSelected) {
                        ButtonDefaults.buttonColors()
                    } else {
                        ButtonDefaults.outlinedButtonColors()
                    },
            ) {
                Text("${if (streaming) minOf(steps, 3) else steps}")
            }
        }
    }

    Spacer(modifier = Modifier.height(12.dp))

    // Frames After EOS
    var framesAfterEos by remember { mutableIntStateOf(prefs.pocketFramesAfterEos) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("Frames After EOS: $framesAfterEos", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Button(
            onClick = {
                framesAfterEos = 3
                prefs.pocketFramesAfterEos = 3
            },
            enabled = framesAfterEos != 3,
        ) {
            Text("Reset")
        }
    }
    Text(
        "Extra frames to generate after end-of-speech detection.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Slider(
        value = framesAfterEos.toFloat(),
        onValueChange = { framesAfterEos = it.toInt() },
        onValueChangeFinished = { prefs.pocketFramesAfterEos = framesAfterEos },
        valueRange = 1f..5f,
        steps = 3,
    )

    Spacer(modifier = Modifier.height(12.dp))

    // Decoding Mode

    Text("Decoding Mode", fontWeight = FontWeight.Medium)
    Text(
        "Batch: Higher quality, collect all frames first. Streaming: Lower latency, adaptive chunking.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(vertical = 8.dp),
    ) {
        listOf("batch" to "Batch (Quality)", "streaming" to "Streaming (Fast)").forEach { (mode, label) ->
            val isSelected = decodingMode == mode
            Button(
                onClick = {
                    decodingMode = mode
                    prefs.pocketDecodingMode = mode
                },
                colors =
                    if (isSelected) {
                        ButtonDefaults.buttonColors()
                    } else {
                        ButtonDefaults.outlinedButtonColors()
                    },
            ) {
                Text(label)
            }
        }
    }

    Spacer(modifier = Modifier.height(12.dp))

    // Decode Chunk Size (only visible in batch mode)
    if (decodingMode == "batch") {
        var chunkSize by remember { mutableIntStateOf(prefs.pocketDecodeChunkSize) }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Decode Chunk Size: $chunkSize frames", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Button(
                onClick = {
                    chunkSize = 15
                    prefs.pocketDecodeChunkSize = 15
                },
                enabled = chunkSize != 15,
            ) {
                Text("Reset")
            }
        }
        Text(
            "Frames per decode batch. Higher = faster but more memory. Default: 15",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = chunkSize.toFloat(),
            onValueChange = { chunkSize = it.toInt() },
            onValueChangeFinished = { prefs.pocketDecodeChunkSize = chunkSize },
            valueRange = 5f..30f,
            steps = 4,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KokoroGeneration(prefs: PrefsManager) {
    var kokoroMode by remember { mutableStateOf(prefs.kokoroGenerationMode) }

    Text("Kokoro Generation Mode", fontWeight = FontWeight.Medium)
    Text(
        "Auto uses coroutine-optimized chunking by text length. Streaming lowers start latency. Batch prioritizes quality.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
    ) {
        listOf(
            "auto" to "Auto (Optimized)",
            "streaming" to "Streaming",
            "batch" to "Batch",
        ).forEach { (mode, label) ->
            val isSelected = kokoroMode == mode
            OutlinedButton(
                onClick = {
                    kokoroMode = mode
                    prefs.kokoroGenerationMode = mode
                },
                colors =
                    if (isSelected) {
                        ButtonDefaults.buttonColors()
                    } else {
                        ButtonDefaults.outlinedButtonColors()
                    },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(label)
            }
        }
    }
}
