package app.earmark.earmark_app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.earmark.earmark_app.data.NextcloudConfig
import app.earmark.earmark_app.data.Recording
import app.earmark.earmark_app.data.RecordingStatus
import app.earmark.earmark_app.data.recipeById
import app.earmark.earmark_app.ui.components.EarmarkCard
import app.earmark.earmark_app.ui.components.EmptyState
import app.earmark.earmark_app.ui.components.StatusPill
import app.earmark.earmark_app.ui.components.ThinProgress
import app.earmark.earmark_app.ui.components.WaveformMark
import app.earmark.earmark_app.ui.components.Wordmark
import app.earmark.earmark_app.util.TimeFormat

@Composable
fun HomeScreen(
    recordings: List<Recording>,
    nextcloud: NextcloudConfig,
    onOpenRecording: (String) -> Unit,
    onRecord: () -> Unit,
    onAddProvider: () -> Unit,
    onOpenNextcloud: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(recordings, query) {
        val needle = query.trim().lowercase()
        if (needle.isBlank()) recordings else recordings.filter { recording ->
            recording.title.lowercase().contains(needle) ||
                recording.gist.lowercase().contains(needle) ||
                recording.summary.orEmpty().lowercase().contains(needle) ||
                recording.transcript.any { it.text.lowercase().contains(needle) } ||
                recipeById(recording.recipeId).name.lowercase().contains(needle)
        }
    }
    val grouped = remember(filtered) {
        filtered.groupBy { TimeFormat.dayLabel(it.createdAt) }
    }
    val totalDuration = remember(recordings) { recordings.sumOf { it.durationMs } }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Wordmark(modifier = Modifier.weight(1f))
                NextcloudChip(nextcloud, onOpenNextcloud)
            }
            Text(
                text = if (recordings.isEmpty()) "Nothing recorded yet"
                else "${recordings.size} recording${if (recordings.size == 1) "" else "s"} · ${TimeFormat.approximateMinutes(totalDuration)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
            Spacer(Modifier.height(18.dp))
            SearchField(query, { query = it })
        }

        if (recordings.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    WaveformMark(
                        modifier = Modifier.size(width = 200.dp, height = 130.dp),
                        barsColor = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        "Your conversations,\nremembered.",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Record a meeting, lecture or voice memo. Earmark keeps the audio on this device and turns it into notes through your own AI provider.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = onRecord) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Record first note")
                    }
                    TextButton(onClick = onAddProvider) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add an AI provider")
                    }
                }
            }
        } else if (filtered.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Rounded.Search,
                    title = "No matches",
                    body = "Try a different word, a speaker name or a topic from the notes."
                )
            }
        } else {
            grouped.forEach { (day, dayRecordings) ->
                item(key = "header_$day") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = day,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "${dayRecordings.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(dayRecordings, key = { it.id }) { recording ->
                    RecordingCard(recording, onClick = { onOpenRecording(recording.id) })
                }
            }
        }
    }
}

@Composable
private fun NextcloudChip(config: NextcloudConfig, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (config.connected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                if (config.connected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = if (config.connected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                if (config.connected) "Nextcloud" else "Back up",
                style = MaterialTheme.typography.labelSmall,
                color = if (config.connected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SearchField(value: String, onValueChange: (String) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (value.isBlank()) {
                    Text(
                        "Search recordings, people, ideas",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.tertiary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (value.isNotBlank()) {
                IconButton(
                    onClick = { onValueChange("") },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingCard(recording: Recording, onClick: () -> Unit) {
    val recipe = recipeById(recording.recipeId)
    val busy = recording.isBusy
    EarmarkCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = recording.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = buildMeta(recording),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                when {
                    busy -> CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    recording.status == RecordingStatus.ERROR -> StatusPill(
                        text = "Error",
                        container = MaterialTheme.colorScheme.errorContainer,
                        content = MaterialTheme.colorScheme.onErrorContainer
                    )
                    recording.backedUpAt != null -> StatusPill(
                        text = "Backed up",
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    recording.nextcloudPath != null -> StatusPill(
                        text = "Needs backup",
                        container = MaterialTheme.colorScheme.secondaryContainer,
                        content = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            if (recording.gist.isNotBlank()) {
                Text(
                    text = recording.gist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (busy) {
                ThinProgress()
                Text(
                    text = if (recording.status == RecordingStatus.TRANSCRIBING) "Transcribing with your provider…"
                    else "Writing notes with your provider…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(text = recipe.name)
                    if (recording.speakerCount > 0) {
                        StatusPill(
                            text = "${recording.speakerCount} speaker${if (recording.speakerCount == 1) "" else "s"}"
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = when {
                            !recording.hasTranscript -> "Needs transcript"
                            recording.summary.isNullOrBlank() -> "Ready for notes"
                            else -> "v${maxOf(1, recording.summaryVersion)} notes"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (!recording.hasTranscript) MaterialTheme.colorScheme.tertiary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun buildMeta(recording: Recording): String = buildList {
    add(TimeFormat.duration(recording.durationMs))
    add(recipeById(recording.recipeId).name)
    if (recording.photos.isNotEmpty()) add("${recording.photos.size} photo${if (recording.photos.size == 1) "" else "s"}")
    if (recording.earmarks.isNotEmpty()) add("${recording.earmarks.size} earmark${if (recording.earmarks.size == 1) "" else "s"}")
    if (recording.tasks.isNotEmpty()) add("${recording.tasks.count { !it.done }} task${if (recording.tasks.count { !it.done } == 1) "" else "s"}")
}.joinToString(" · ")
