package app.chronik.chronik_app.data

import java.util.UUID

enum class ProviderProtocol(val label: String) {
    OPENAI("OpenAI-compatible"),
    ANTHROPIC("Anthropic"),
    GEMINI("Gemini")
}

data class ModelInfo(
    val id: String = "",
    val chat: Boolean = false,
    val transcription: Boolean = false,
    val diarization: Boolean = false,
    val note: String? = null
)

data class ProviderConfig(
    val id: String = "",
    val name: String = "",
    val protocol: ProviderProtocol = ProviderProtocol.OPENAI,
    val baseUrl: String = "",
    val chatModel: String? = null,
    val transcriptionModel: String? = null,
    val transcriptionEnabled: Boolean = true,
    val speakerLabels: Boolean = true,
    val models: List<ModelInfo> = emptyList(),
    val modelsFetchedAt: Long? = null,
    val modelsError: String? = null,
    /** "chat", "transcription", or "both"; custom endpoints are scoped to one capability. */
    val role: String = "both"
) {
    val chatModels: List<ModelInfo> get() = models.filter { it.chat }
    val transcriptionModels: List<ModelInfo> get() = models.filter { it.transcription }
    val allModelIds: List<String> get() = models.map { it.id }
}

data class TranscriptSegment(
    val startMs: Long = 0,
    val endMs: Long = 0,
    val text: String = "",
    val speaker: String? = null
)

data class TaskItem(
    val id: String = "",
    val text: String = "",
    val owner: String? = null,
    val due: String? = null,
    val done: Boolean = false,
    val recordingId: String = "",
    val recordingTitle: String = "",
    val timestampMs: Long? = null
)

data class TranscriptVersion(
    val version: Int = 1,
    val model: String = "",
    val provider: String = "",
    val createdAt: Long = 0L,
    val segments: List<TranscriptSegment> = emptyList(),
    val speakerCount: Int = 0
)

data class SummaryVersion(
    val version: Int = 1,
    val recipeId: String = "meeting",
    val recipeName: String = "",
    val model: String = "",
    val provider: String = "",
    val markdown: String = "",
    val gist: String = "",
    val tasks: List<TaskItem> = emptyList(),
    val createdAt: Long = 0L,
    val photoIds: List<String> = emptyList()
)

data class PhotoAttachment(
    val id: String = "",
    val fileName: String = "",
    val offsetMs: Long = 0L,
    val duringPause: Boolean = false,
    val createdAt: Long = 0L,
    val userCaption: String? = null
)

data class ChatMessage(
    val id: String = "",
    val role: String = "user",
    val text: String = "",
    val createdAt: Long = 0L
) {
    val isUser: Boolean get() = role == "user"
}

data class DaybookRecap(
    val key: String = "",
    val markdown: String = "",
    val model: String = "",
    val provider: String = "",
    val createdAt: Long = 0L
)

data class Recording(
    val id: String = "",
    val folderName: String = "",
    val title: String = "",
    /** auto, manual, or null for legacy recordings. */
    val titleSource: String? = null,
    val createdAt: Long = 0L,
    val durationMs: Long = 0L,
    val audioFile: String = "",
    val recipeId: String = "meeting",
    val status: String = "ready",
    val transcript: List<TranscriptSegment> = emptyList(),
    val speakers: Map<String, String> = emptyMap(),
    val transcriptVersion: Int = 0,
    val transcriptModel: String? = null,
    val transcriptProvider: String? = null,
    val transcriptVersions: List<TranscriptVersion> = emptyList(),
    val summary: String? = null,
    val summaryVersion: Int = 0,
    val summaryModel: String? = null,
    val summaryProvenance: String? = null,
    val summaryVersions: List<SummaryVersion> = emptyList(),
    val gist: String = "",
    val tasks: List<TaskItem> = emptyList(),
    val marks: List<Long> = emptyList(),
    val photos: List<PhotoAttachment> = emptyList(),
    val chat: List<ChatMessage> = emptyList(),
    val nextcloudPath: String? = null,
    val backedUpAt: Long? = null,
    /** Last local content change; used for multi-device sync conflict checks. */
    val updatedAt: Long = 0L,
    val error: String? = null
) {
    val speakerCount: Int
        get() = transcript.mapNotNull { it.speaker }.distinct().size

    val hasTranscript: Boolean
        get() = transcript.isNotEmpty()

    val isBusy: Boolean
        get() = status == RecordingStatus.TRANSCRIBING || status == RecordingStatus.GENERATING

    fun effectiveTranscriptVersions(): List<TranscriptVersion> {
        if (transcriptVersions.isNotEmpty()) return transcriptVersions.sortedBy { it.version }
        if (transcript.isEmpty()) return emptyList()
        return listOf(
            TranscriptVersion(
                version = maxOf(1, transcriptVersion),
                model = transcriptModel.orEmpty(),
                provider = transcriptProvider.orEmpty(),
                createdAt = createdAt,
                segments = transcript,
                speakerCount = speakerCount
            )
        )
    }

    fun effectiveSummaryVersions(): List<SummaryVersion> {
        if (summaryVersions.isNotEmpty()) return summaryVersions.sortedBy { it.version }
        if (summary.isNullOrBlank()) return emptyList()
        return listOf(
            SummaryVersion(
                version = maxOf(1, summaryVersion),
                recipeId = recipeId,
                recipeName = summaryProvenance?.substringBefore(" · ").orEmpty(),
                model = summaryModel.orEmpty(),
                markdown = summary,
                gist = gist,
                tasks = tasks,
                createdAt = createdAt
            )
        )
    }

    fun transcriptModelLine(): String {
        val model = transcriptModel.orEmpty()
        val provider = transcriptProvider.orEmpty()
        return listOf(model, provider).filter { it.isNotBlank() }.joinToString(" · ")
            .ifBlank { "Model not recorded" }
    }

    fun speakerDisplay(label: String?): String {
        if (label.isNullOrBlank()) return "Speaker"
        speakers[label]?.takeIf { it.isNotBlank() }?.let { return it }
        return if (label.startsWith("S") && label.drop(1).toIntOrNull() != null) {
            "Speaker ${label.drop(1)}"
        } else {
            label
        }
    }
}

object RecordingStatus {
    const val READY = "ready"
    const val TRANSCRIBING = "transcribing"
    const val GENERATING = "generating"
    const val ERROR = "error"
}

data class RecordingDraft(
    val id: String = UUID.randomUUID().toString(),
    val folderName: String = "",
    val title: String = "",
    val startedAt: Long = System.currentTimeMillis()
)

data class NextcloudConfig(
    val serverUrl: String = "",
    val loginName: String = "",
    val folder: String = "Chronik",
    val connected: Boolean = false
) {
    val davRoot: String
        get() = serverUrl.trimEnd('/') + "/remote.php/dav/files/" + encodePathSegment(loginName) + "/"
}

fun encodePathSegment(value: String): String =
    java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")
