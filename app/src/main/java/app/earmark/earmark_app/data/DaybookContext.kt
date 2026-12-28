package app.earmark.earmark_app.data

import app.earmark.earmark_app.util.TimeFormat
import java.time.LocalDate

/** Material sent to the model for day/week recaps and questions. */
object DaybookContext {
    private const val MAX_CHARS = 110_000

    fun forRecordings(recordings: List<Recording>): String {
        if (recordings.isEmpty()) return ""
        val perRecording = (MAX_CHARS / recordings.size).coerceIn(2_500, 14_000)
        return recordings.sortedBy { it.createdAt }.joinToString("\n\n") { recording ->
            buildString {
                appendLine("RECORDING: ${recording.title}")
                appendLine("DATE: ${TimeFormat.dateTime(recording.createdAt)} · ${TimeFormat.duration(recording.durationMs)}")
                val labels = recording.transcript.mapNotNull { it.speaker }.distinct().sorted()
                if (labels.isNotEmpty()) appendLine("SPEAKERS (local to this recording only): ${labels.joinToString(", ")}")
                val summary = recording.summary?.takeIf { it.isNotBlank() }
                if (summary != null) {
                    appendLine("NOTES:")
                    appendLine(summary.take(perRecording / 2))
                }
                val transcript = recording.transcript.joinToString("\n") { segment ->
                    val who = segment.speaker?.let { "$it: " }.orEmpty()
                    "[${TimeFormat.timestamp(segment.startMs)}] $who${segment.text}"
                }.trim()
                if (transcript.isNotBlank()) {
                    appendLine("TRANSCRIPT:")
                    appendLine(transcript.take(perRecording))
                } else if (summary == null) {
                    appendLine("No transcript or notes yet.")
                }
            }.trim()
        }
    }

    fun forWeek(
        days: List<Triple<LocalDate, List<Recording>, DaybookRecap?>>,
        maxChars: Int = MAX_CHARS
    ): String {
        if (days.isEmpty()) return ""
        val perDay = (maxChars / days.size).coerceIn(2_000, 12_000)
        return days.joinToString("\n\n") { (date, recordings, recap) ->
            buildString {
                appendLine("DAY: ${date} (${TimeFormat.dateLabel(date)})")
                if (!recap?.markdown.isNullOrBlank()) {
                    appendLine("DAY RECAP:")
                    appendLine(recap.markdown.take(perDay))
                }
                recordings.sortedBy { it.createdAt }.forEach { recording ->
                    appendLine("RECORDING: ${recording.title} · ${TimeFormat.timestamp(recording.createdAt)} · ${TimeFormat.duration(recording.durationMs)}")
                    val summary = recording.summary?.takeIf { it.isNotBlank() }
                    if (summary != null) appendLine("NOTES: ${summary.take(perDay / 4)}")
                }
            }.trim()
        }
    }
}
