package app.chronik.chronik_app.data

import android.content.Context
import com.google.gson.GsonBuilder
import app.chronik.chronik_app.BuildConfig
import app.chronik.chronik_app.util.TimeFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BundleExporter(
    private val context: Context,
    private val library: LibraryRepository
) {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    suspend fun exportFolder(recording: Recording, destinationRoot: File): File =
        withContext(Dispatchers.IO) {
            val root = File(destinationRoot, recording.folderName)
            if (root.exists()) root.deleteRecursively()
            root.mkdirs()

            val audioSource = library.audioFile(recording)
            if (audioSource.exists()) {
                val audioTarget = File(root, "audio/${audioSource.name}")
                audioTarget.parentFile?.mkdirs()
                audioSource.copyTo(audioTarget, overwrite = true)
            }

            recording.photos.forEach { photo ->
                val source = library.photoFile(recording, photo)
                if (source.exists()) {
                    val target = File(root, "images/${photo.fileName}")
                    target.parentFile?.mkdirs()
                    source.copyTo(target, overwrite = true)
                }
            }
            if (recording.photos.isNotEmpty()) {
                File(root, "photos.json").writeText(gson.toJson(recording.photos))
            }

            val transcript = recording.transcript
            val transcriptVersions = recording.effectiveTranscriptVersions()
            File(root, "transcript").mkdirs()
            File(root, "transcript/latest.json").writeText(
                gson.toJson(
                    mapOf(
                        "version" to maxOf(1, recording.transcriptVersion),
                        "model" to recording.transcriptModel,
                        "provider" to recording.transcriptProvider,
                        "segments" to transcript,
                        "speaker_count" to recording.speakerCount
                    )
                )
            )
            File(root, "transcript/latest.md").writeText(transcriptMarkdown(recording))
            File(root, "transcript/latest.srt").writeText(srt(transcript))
            File(root, "transcript/latest.vtt").writeText(vtt(transcript))
            transcriptVersions.forEach { version ->
                File(root, "transcript/v${version.version}.json").writeText(
                    gson.toJson(
                        mapOf(
                            "version" to version.version,
                            "model" to version.model,
                            "provider" to version.provider,
                            "created_at" to version.createdAt,
                            "segments" to version.segments,
                            "speaker_count" to version.speakerCount
                        )
                    )
                )
            }

            File(root, "speakers.json").writeText(
                gson.toJson(
                    transcript.mapNotNull { it.speaker }.distinct().associateWith {
                        recording.speakerDisplay(it)
                    }
                )
            )
            File(root, "notes").mkdirs()
            File(root, "notes/latest.md").writeText("")
            File(root, "timeline.json").writeText(
                gson.toJson(
                    mapOf(
                        "marks_ms" to recording.marks,
                        "pauses" to emptyList<Map<String, Long>>()
                    )
                )
            )
            File(root, "tasks").mkdirs()
            File(root, "tasks/action-items.json").writeText(gson.toJson(recording.tasks))
            File(root, "tasks/action-items.ics").writeText(ics(recording))

            val summaryVersions = recording.effectiveSummaryVersions()
            if (summaryVersions.isNotEmpty()) {
                File(root, "ai").mkdirs()
                File(root, "ai/provenance").mkdirs()
                File(root, "ai/recipes").mkdirs()
                summaryVersions.forEach { version ->
                    val recipe = recipeById(version.recipeId)
                    val recipeName = version.recipeName.ifBlank { recipe.name }
                    File(root, "ai/summary_v${version.version}.md").writeText(version.markdown)
                    File(root, "ai/summary_v${version.version}.json").writeText(
                        gson.toJson(
                            mapOf(
                                "id" to "summary_v${version.version}",
                                "kind" to "summary",
                                "version" to version.version,
                                "recipe_id" to version.recipeId,
                                "recipe_name" to recipeName,
                                "model" to version.model,
                                "provider" to version.provider,
                                "photo_ids" to version.photoIds,
                                "markdown" to version.markdown,
                                "created_at" to version.createdAt
                            )
                        )
                    )
                    val provenance = listOf(recipeName, version.model, version.provider)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    File(root, "ai/provenance/summary_v${version.version}.json").writeText(
                        gson.toJson(
                            mapOf(
                                "recipe_id" to version.recipeId,
                                "recipe_name" to recipeName,
                                "model" to version.model,
                                "provider" to version.provider,
                                "photo_ids" to version.photoIds,
                                "provenance" to provenance,
                                "generated_at" to version.createdAt
                            )
                        )
                    )
                    val recipeFile = File(root, "ai/recipes/${recipe.id}.md")
                    if (!recipeFile.exists()) {
                        recipeFile.writeText("# ${recipe.name}\n\n${recipe.prompt.trim()}\n")
                    }
                }
            }

            File(root, "chats").mkdirs()
            File(root, "chats/chat.json").writeText(gson.toJson(recording.chat))
            if (recording.chat.isNotEmpty()) {
                File(root, "chats/chat.md").writeText(
                    recording.chat.joinToString("\n\n") { message ->
                        "**${if (message.isUser) "You" else "Chronik"}:** ${message.text}"
                    }
                )
            }
            File(root, "session.json").writeText(
                gson.toJson(
                    mapOf(
                        "id" to recording.id,
                        "title" to recording.title,
                        "createdAt" to recording.createdAt,
                        "updatedAt" to recording.updatedAt,
                        "durationMs" to recording.durationMs,
                        "audio" to recording.audioFile,
                        "recipeId" to recording.recipeId,
                        "speakerCount" to recording.speakerCount,
                        "transcriptVersion" to recording.transcriptVersion,
                        "transcriptModel" to recording.transcriptModel,
                        "transcriptProvider" to recording.transcriptProvider,
                        "transcriptVersions" to transcriptVersions.size,
                        "summaryVersion" to recording.summaryVersion,
                        "summaryVersions" to summaryVersions.size,
                        "chatMessages" to recording.chat.size,
                        "photos" to recording.photos.size,
                        "marks" to recording.marks
                    )
                )
            )
            File(root, "index.html").writeText(offlineViewer(recording))

            val manifest = buildManifest(root, recording)
            File(root, "manifest.json").writeText(gson.toJson(manifest))
            root
        }

    suspend fun exportZip(recording: Recording): File = withContext(Dispatchers.IO) {
        val root = File(context.cacheDir, "exports")
        root.mkdirs()
        val folder = exportFolder(recording, root)
        val zip = File(root, "${recording.folderName}.zip")
        if (zip.exists()) zip.delete()
        ZipOutputStream(FileOutputStream(zip)).use { out ->
            folder.walkTopDown().filter { it.isFile }.forEach { file ->
                val relative = file.relativeTo(folder).path.replace('\\', '/')
                out.putNextEntry(ZipEntry(relative))
                file.inputStream().use { it.copyTo(out) }
                out.closeEntry()
            }
        }
        zip
    }

    private fun buildManifest(root: File, recording: Recording): Map<String, Any> {
        val files = root.walkTopDown()
            .filter { it.isFile && it.name != "manifest.json" }
            .map { file ->
                val relative = file.relativeTo(root).path.replace('\\', '/')
                mapOf(
                    "path" to relative,
                    "size" to file.length(),
                    "sha256" to sha256(file)
                )
            }
            .sortedBy { it["path"] as String }
            .toList()
        return mapOf(
            "format" to "chronik.bundle/2",
            "app" to "Chronik",
            "version" to BuildConfig.VERSION_NAME,
            "generated_at" to System.currentTimeMillis(),
            "updated_at" to recording.updatedAt,
            "recording_id" to recording.id,
            "title" to recording.title,
            "files" to files
        )
    }

    private fun transcriptMarkdown(recording: Recording): String = buildString {
        if (recording.transcript.isEmpty()) {
            appendLine("_No transcript yet._")
            return@buildString
        }
        recording.transcript.forEach { segment ->
            append("[${TimeFormat.timestamp(segment.startMs)}] ")
            segment.speaker?.let { append("${recording.speakerDisplay(it)}: ") }
            appendLine(segment.text)
        }
    }

    private fun srt(segments: List<TranscriptSegment>): String = buildString {
        segments.forEachIndexed { index, segment ->
            appendLine(index + 1)
            appendLine("${TimeFormat.srtTime(segment.startMs)} --> ${TimeFormat.srtTime(segment.endMs)}")
            appendLine(segment.text)
            appendLine()
        }
    }

    private fun vtt(segments: List<TranscriptSegment>): String = buildString {
        appendLine("WEBVTT")
        appendLine()
        segments.forEachIndexed { index, segment ->
            appendLine(index + 1)
            appendLine("${TimeFormat.vttTime(segment.startMs)} --> ${TimeFormat.vttTime(segment.endMs)}")
            appendLine(segment.text)
            appendLine()
        }
    }

    private fun ics(recording: Recording): String = buildString {
        appendLine("BEGIN:VCALENDAR")
        appendLine("VERSION:2.0")
        appendLine("PRODID:-//Chronik//Action Items//EN")
        appendLine("CALSCALE:GREGORIAN")
        recording.tasks.forEach { task ->
            appendLine("BEGIN:VTODO")
            appendLine("UID:${task.id}@chronik")
            appendLine("DTSTAMP:${utcStamp(recording.createdAt)}")
            appendLine("SUMMARY:${icsEscape(task.text)}")
            if (!task.owner.isNullOrBlank()) appendLine("DESCRIPTION:Owner: ${icsEscape(task.owner)}")
            if (task.due.isNullOrBlank()) {
                appendLine("DUE;VALUE=DATE:${utcDate(recording.createdAt)}")
            }
            appendLine("STATUS:${if (task.done) "COMPLETED" else "NEEDS-ACTION"}")
            appendLine("END:VTODO")
        }
        appendLine("END:VCALENDAR")
    }

    private fun utcStamp(ms: Long): String {
        val format = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date(ms))
    }

    private fun utcDate(ms: Long): String {
        val format = SimpleDateFormat("yyyyMMdd", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date(ms))
    }

    private fun icsEscape(value: String): String =
        value.replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace("\n", "\\n")

    private fun offlineViewer(recording: Recording): String {
        val transcriptRows = recording.transcript.joinToString("\n") { segment ->
            "<div class=\"line\"><span class=\"ts\">${TimeFormat.timestamp(segment.startMs)}</span>" +
                (segment.speaker?.let { "<span class=\"who\">${escapeHtml(recording.speakerDisplay(it))}</span>" } ?: "") +
                "<span class=\"text\">${escapeHtml(segment.text)}</span></div>"
        }
        val summaryHtml = markdownToHtml(recording.summary.orEmpty())
        val photosHtml = recording.photos.sortedBy { it.offsetMs }.joinToString("") { photo ->
            "<figure><img src=\"images/${escapeHtml(photo.fileName)}\" alt=\"Photo captured at ${TimeFormat.timestamp(photo.offsetMs)}\">" +
                "<figcaption>Photo at ${TimeFormat.timestamp(photo.offsetMs)}</figcaption></figure>"
        }
        return """
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${escapeHtml(recording.title)} · Chronik</title>
<style>
:root { color-scheme: light; --ink:#1c1b18; --muted:#6f6a60; --paper:#f7f4ee; --card:#fffdf8; --line:#e4ddd1; --accent:#e85d2a; }
* { box-sizing: border-box; }
body { margin:0; background:var(--paper); color:var(--ink); font: 16px/1.6 -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; }
main { max-width: 820px; margin: 0 auto; padding: 48px 24px 80px; }
.eyebrow { font-size:12px; letter-spacing:.16em; text-transform:uppercase; color:var(--accent); font-weight:700; }
h1 { font-family: Georgia, "Times New Roman", serif; font-size: 44px; line-height:1.08; margin: 10px 0 8px; letter-spacing:-.02em; }
.meta { color:var(--muted); margin-bottom: 34px; }
section { background:var(--card); border:1px solid var(--line); border-radius:24px; padding:26px; margin:18px 0; }
h2 { font-family: Georgia, serif; font-size:26px; margin:0 0 14px; }
h3 { font-size:18px; margin:22px 0 8px; }
p, li { color:#2f2c26; }
.line { display:grid; grid-template-columns: 58px 110px 1fr; gap: 12px; padding: 9px 0; border-bottom:1px solid var(--line); }
.line:last-child { border-bottom:0; }
.ts { color:var(--accent); font-variant-numeric: tabular-nums; font-weight:700; }
.who { color:var(--muted); font-weight:600; }
.photos { display:grid; grid-template-columns:repeat(auto-fit,minmax(210px,1fr)); gap:14px; }
.photos figure { margin:0; background:var(--paper); border:1px solid var(--line); border-radius:14px; overflow:hidden; }
.photos img { display:block; width:100%; height:auto; }
.photos figcaption { padding:8px 10px; color:var(--muted); font-size:14px; }
@media (max-width: 640px) { .line { grid-template-columns: 54px 1fr; } .who { grid-column:2; } .text { grid-column:2; } h1 { font-size:34px; } }
</style>
</head>
<body>
<main>
<div class="eyebrow">Chronik recording</div>
<h1>${escapeHtml(recording.title)}</h1>
<div class="meta">${escapeHtml(TimeFormat.dateTime(recording.createdAt))} · ${TimeFormat.duration(recording.durationMs)} · ${recording.speakerCount} speakers</div>
<section><h2>Notes</h2>$summaryHtml</section>
${if (photosHtml.isNotBlank()) "<section><h2>Captured photos</h2><div class=\"photos\">$photosHtml</div></section>" else ""}
<section><h2>Transcript</h2>$transcriptRows</section>
</main>
</body>
</html>
""".trimIndent()
    }

    private fun markdownToHtml(markdown: String): String {
        if (markdown.isBlank()) return "<p><em>No summary generated yet.</em></p>"
        val out = StringBuilder()
        var inList = false
        markdown.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("- ") || line.startsWith("* ")) {
                if (!inList) { out.append("<ul>"); inList = true }
                out.append("<li>").append(inline(escapeHtml(line.drop(2)))).append("</li>")
            } else {
                if (inList) { out.append("</ul>"); inList = false }
                when {
                    line.isBlank() -> Unit
                    line.startsWith("### ") -> out.append("<h3>").append(inline(escapeHtml(line.drop(4)))).append("</h3>")
                    line.startsWith("## ") -> out.append("<h2>").append(inline(escapeHtml(line.drop(3)))).append("</h2>")
                    line.startsWith("# ") -> out.append("<h1>").append(inline(escapeHtml(line.drop(2)))).append("</h1>")
                    else -> out.append("<p>").append(inline(escapeHtml(line))).append("</p>")
                }
            }
        }
        if (inList) out.append("</ul>")
        return out.toString()
    }

    private fun inline(value: String): String =
        value.replace(Regex("\\*\\*(.+?)\\*\\*"), "<strong>$1</strong>")
            .replace(Regex("`(.+?)`"), "<code>$1</code>")

    private fun escapeHtml(value: String): String =
        value.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { String.format(Locale.US, "%02x", it) }
    }
}
