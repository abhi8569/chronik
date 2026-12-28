package app.earmark.earmark_app.ui.tasks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.earmark.earmark_app.data.Recording
import app.earmark.earmark_app.data.TaskItem
import app.earmark.earmark_app.ui.components.EarmarkCard
import app.earmark.earmark_app.ui.components.EmptyState

@Composable
fun TasksScreen(
    recordings: List<Recording>,
    onOpenRecording: (String) -> Unit,
    onToggleTask: (recordingId: String, taskId: String, done: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val tasks = remember(recordings) {
        recordings.flatMap { recording ->
            recording.tasks.map { task ->
                task.copy(
                    recordingId = recording.id,
                    recordingTitle = recording.title
                )
            }
        }.sortedWith(compareBy<TaskItem> { it.done }.thenBy { it.recordingTitle.lowercase() })
    }
    val openCount = tasks.count { !it.done }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                "Tasks",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                if (tasks.isEmpty()) "Action items from your notes will collect here."
                else "$openCount open · ${tasks.size - openCount} done",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 14.dp)
            )
        }
        if (tasks.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Rounded.TaskAlt,
                    title = "Nothing to do yet",
                    body = "Generate notes with a recipe that includes action items. They will appear here with owners and due dates."
                )
            }
        } else {
            itemsIndexed(
                tasks,
                key = { index, task -> "${task.recordingId}_${task.id}_$index" }
            ) { _, task ->
                TaskCard(
                    task = task,
                    onToggle = { done -> onToggleTask(task.recordingId, task.id, done) },
                    onOpenRecording = { onOpenRecording(task.recordingId) }
                )
            }
        }
    }
}

@Composable
private fun TaskCard(
    task: TaskItem,
    onToggle: (Boolean) -> Unit,
    onOpenRecording: () -> Unit
) {
    EarmarkCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 16.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Checkbox(
                checked = task.done,
                onCheckedChange = onToggle,
                modifier = Modifier.padding(top = 1.dp)
            )
            Column(
                modifier = Modifier.weight(1f).padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = task.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (task.done) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (task.done) TextDecoration.LineThrough else null
                )
                val detail = buildList {
                    task.owner?.let { add(it) }
                    task.due?.let { add("Due $it") }
                }.joinToString(" · ")
                if (detail.isNotBlank()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.TaskAlt,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = task.recordingTitle.ifBlank { "Recording" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(onClick = onOpenRecording)
                    )
                }
            }
        }
    }
}
