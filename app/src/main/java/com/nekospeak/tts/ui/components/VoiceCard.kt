package com.nekospeak.tts.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekospeak.tts.data.DownloadState
import com.nekospeak.tts.ui.viewmodel.Voice
import com.nekospeak.tts.i18n.Text

@Composable
fun VoiceCard(
    voice: Voice,
    isSelected: Boolean,
    onVoiceSelected: () -> Unit,
    onDownload: () -> Unit,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isDownloaded = voice.downloadState == DownloadState.Downloaded
    val isDownloading = voice.downloadState == DownloadState.Downloading
    val engineLabel =
        when {
            voice.isCloned -> "Cloned"
            voice.modelType == "pocket_v1" -> "Pocket"
            voice.modelType == "kokoro_v1.0" -> "Kokoro"
            voice.modelType == "paradee_v1.3_en" -> "Paradee"
            voice.modelType == "kitten2_nano_en" -> "Kitten 2 Nano"
            voice.modelType == "kitten2_mini_en" -> "Kitten 2 Mini"
            voice.modelType == "phonon_40m_en" -> "Phonon"
                voice.modelType == "reverb_q8" -> "Reverb"
                voice.modelType.startsWith("mithi_") -> "Mithi"
                voice.modelType.startsWith("indic_tiny_") -> "Indic Tiny"
            voice.modelType == "kitten_nano" -> "Kitten"
            voice.modelType.startsWith("piper") -> "Piper"
            else -> ""
        }
    val details =
        listOf(engineLabel, voice.gender, voice.language, voice.region)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" · ")

    Card(
        modifier = modifier.fillMaxWidth().semantics { selected = isSelected }.clickable(onClick = onVoiceSelected),
        colors =
            CardDefaults.cardColors(
                containerColor =
                    when {
                        isSelected -> MaterialTheme.colorScheme.primaryContainer
                        voice.isCloned -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.3f)
                        else -> MaterialTheme.colorScheme.surface
                    },
            ),
        shape = RoundedCornerShape(16.dp),
        border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
                Text(
                    voice.name,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!isDownloaded && !isDownloading) {
                    IconButton(onClick = onDownload) {
                        Icon(Icons.Default.KeyboardArrowDown, "Download Voice", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (voice.isCloned && onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, "Delete ${voice.name}", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            // Metadata gets the FULL card width and may wrap at large font scales.
            // These are labels, not no-op chips competing with the download action.
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            voice.metadata?.let { info ->
                Text("${info.quality} · ${info.speakerCount} speaker(s)" + if (info.speakerCount > 1) " · uses speaker 0" else "", style = MaterialTheme.typography.bodySmall)
                val links = androidx.compose.ui.platform.LocalUriHandler.current
                info.modelCardUrl?.let { url -> androidx.compose.material3.TextButton(onClick = { links.openUri(url) }) { Text("Voice source & license") } }
            }
            if (isDownloading) {
                Text("Downloading ${(voice.downloadProgress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                LinearProgressIndicator(
                    progress = { voice.downloadProgress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
