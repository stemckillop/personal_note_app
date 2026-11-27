package com.squishy.mynotesapp.ui.notes

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.runtime.produceState
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.squishy.mynotesapp.data.local.NoteEntity
import com.squishy.mynotesapp.data.local.NoteType
import com.squishy.mynotesapp.data.media.PlaybackState
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoteCard(
    note: NoteEntity,
    playback: PlaybackState,
    onActionedChange: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenImage: () -> Unit,
    onTogglePlayback: () -> Unit,
    onSendToTaskApp: () -> Unit,
    loadImage: suspend (NoteEntity) -> Any?,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (note.isActioned) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (note.isActioned) 0.dp else 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(onClick = onEdit, onLongClick = { menuOpen = true }),
    ) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (note.isActioned) 0.6f else 1f)
                    .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Header row leaves room on the right for the checkbox.
                Text(
                    text = note.title.ifBlank { defaultTitle(note) },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (note.isActioned) TextDecoration.LineThrough else null,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(end = 36.dp)
                        .heightIn(min = 24.dp),
                )

                when (note.type) {
                    NoteType.TEXT -> Unit
                    NoteType.IMAGE -> {
                        val model = rememberImageModel(note, loadImage)
                        if (model == null) {
                            // Encrypted image still decrypting.
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            )
                        } else {
                            AsyncImage(
                                model = model,
                                contentDescription = note.text.ifBlank { "Image note" },
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 240.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onOpenImage),
                            )
                        }
                    }
                    NoteType.VOICE -> VoiceMemoPlayer(note, playback, onTogglePlayback)
                }

                if (note.text.isNotBlank()) {
                    Text(
                        text = note.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textDecoration = if (note.isActioned && note.type == NoteType.TEXT) {
                            TextDecoration.LineThrough
                        } else {
                            null
                        },
                        maxLines = 12,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (note.linkedTaskId != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.TaskAlt,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "In task app",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            Checkbox(
                checked = note.isActioned,
                onCheckedChange = onActionedChange,
                modifier = Modifier.align(Alignment.TopEnd),
            )

            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Edit") },
                    leadingIcon = { Icon(Icons.Default.Edit, null) },
                    onClick = { menuOpen = false; onEdit() },
                )
                DropdownMenuItem(
                    text = { Text(if (note.linkedTaskId == null) "Send to task app" else "Send to task app again") },
                    leadingIcon = { Icon(Icons.Default.AddTask, null) },
                    onClick = { menuOpen = false; onSendToTaskApp() },
                )
                DropdownMenuItem(
                    text = { Text("Delete") },
                    leadingIcon = { Icon(Icons.Default.Delete, null) },
                    onClick = { menuOpen = false; onDelete() },
                )
            }
        }
    }
}

@Composable
private fun VoiceMemoPlayer(note: NoteEntity, playback: PlaybackState, onToggle: () -> Unit) {
    val isThis = playback.noteId == note.id
    val playing = isThis && playback.isPlaying
    val total = if (isThis && playback.durationMs > 0) playback.durationMs else note.durationMs
    val position = if (isThis) playback.positionMs else 0L

    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = onToggle) {
            Icon(
                if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (playing) "Pause" else "Play",
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            LinearProgressIndicator(
                progress = { if (total > 0) (position.toFloat() / total).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Mic,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (isThis) "${formatDuration(position)} / ${formatDuration(total)}" else formatDuration(total),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** File for normal images; decrypted bytes (memory only) for encrypted ones. Null while decrypting. */
@Composable
fun rememberImageModel(note: NoteEntity, loadImage: suspend (NoteEntity) -> Any?): Any? {
    if (!note.isEncrypted) return note.mediaPath?.let(::File)
    val model by produceState<Any?>(initialValue = null, note.id, note.mediaPath) { value = loadImage(note) }
    return model
}

private fun defaultTitle(note: NoteEntity) = when (note.type) {
    NoteType.TEXT -> "Untitled"
    NoteType.IMAGE -> "Image"
    NoteType.VOICE -> "Voice memo"
}

fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
