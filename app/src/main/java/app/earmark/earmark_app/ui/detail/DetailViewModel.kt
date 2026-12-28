package app.earmark.earmark_app.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.earmark.earmark_app.AppContainer
import app.earmark.earmark_app.data.ChatMessage
import app.earmark.earmark_app.data.PhotoInput
import app.earmark.earmark_app.data.Recording
import app.earmark.earmark_app.data.RecordingStatus
import app.earmark.earmark_app.data.SummaryVersion
import app.earmark.earmark_app.data.TranscriptVersion
import app.earmark.earmark_app.data.recipeById
import app.earmark.earmark_app.util.Ulid
import app.earmark.earmark_app.util.TimeFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DetailViewModel(
    private val container: AppContainer,
    private val recordingId: String
) : ViewModel() {

    val recording: StateFlow<Recording?> = container.library.recordings
        .map { list -> list.firstOrNull { it.id == recordingId } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = container.library.find(recordingId)
        )

    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private fun photoInputs(recording: Recording): List<PhotoInput> =
        recording.photos.map { photo ->
            PhotoInput(photo, container.library.photoFile(recording, photo))
        }

    fun clearError() {
        _error.value = null
    }

    fun clearNotice() {
        _notice.value = null
    }

    init {
        if (container.preferences.consumeAutoTranscribe(recordingId)) {
            transcribe()
        }
    }

    fun transcribe() {
        if (_busy.value != null) return
        val current = recording.value ?: return
        val provider = container.providers.firstUsableTranscription()
        if (provider == null) {
            _error.value = "No speech-to-text provider is configured. Add one with a transcription model in Settings."
            return
        }
        viewModelScope.launch {
            _busy.value = "transcribe"
            _error.value = null
            _notice.value = null
            container.library.update(current.id) {
                it.copy(status = RecordingStatus.TRANSCRIBING, error = null)
            }
            try {
                val audio = container.library.audioFile(current)
                val result = container.aiService.transcribe(
                    provider = provider,
                    audioFile = audio,
                    durationMs = current.durationMs,
                    identifySpeakers = provider.speakerLabels
                )
                container.library.update(current.id) { latest ->
                    val versions = latest.effectiveTranscriptVersions()
                    val next = (versions.maxOfOrNull { it.version } ?: 0) + 1
                    val version = TranscriptVersion(
                        version = next,
                        model = result.model,
                        provider = provider.name,
                        createdAt = System.currentTimeMillis(),
                        segments = result.segments,
                        speakerCount = result.speakerCount
                    )
                    latest.copy(
                        transcript = result.segments,
                        speakers = result.speakers + latest.speakers,
                        transcriptVersion = next,
                        transcriptModel = result.model,
                        transcriptProvider = provider.name,
                        transcriptVersions = versions + version,
                        status = RecordingStatus.READY,
                        error = null,
                        backedUpAt = null
                    )
                }
                if (container.preferences.autoTitle.value) {
                    val latest = container.library.recordings.value.firstOrNull { it.id == current.id }
                    val chatProvider = container.providers.firstUsableChat()
                    if (latest != null && chatProvider != null && latest.titleSource != "manual") {
                        val title = container.aiService.generateTitle(chatProvider, latest)
                        if (!title.isNullOrBlank()) {
                            container.library.update(current.id) { item ->
                                if (item.titleSource == "manual") item
                                else item.copy(title = title, titleSource = "auto", backedUpAt = null)
                            }
                        }
                    }
                }
                _notice.value = buildString {
                    append("Transcript saved")
                    if (result.model.isNotBlank()) append(" · ${result.model}")
                    if (result.speakerCount > 0) {
                        append(" · ${result.speakerCount} speaker${if (result.speakerCount == 1) "" else "s"}")
                    }
                }
            } catch (e: Exception) {
                val message = e.message ?: "Transcription failed."
                container.library.update(current.id) {
                    it.copy(status = RecordingStatus.ERROR, error = message)
                }
                _error.value = message
            } finally {
                _busy.value = null
            }
        }
    }

    fun generate(recipeId: String) {
        if (_busy.value != null) return
        val current = recording.value ?: return
        val recipe = recipeById(recipeId)
        if (current.transcript.isEmpty()) {
            _error.value = "Transcribe the recording before generating notes."
            return
        }
        val provider = container.providers.firstUsableChat()
        if (provider == null) {
            _error.value = "No AI provider is configured. Add one in Settings first."
            return
        }
        viewModelScope.launch {
            _busy.value = "generate"
            _error.value = null
            _notice.value = null
            container.library.update(current.id) {
                it.copy(status = RecordingStatus.GENERATING, error = null)
            }
            try {
                val result = container.aiService.summarize(
                    provider = provider,
                    recipe = recipe,
                    recording = current.copy(recipeId = recipe.id),
                    photos = photoInputs(current)
                )
                var newVersion = 1
                container.library.update(current.id) { latest ->
                    val versions = latest.effectiveSummaryVersions()
                    newVersion = (versions.maxOfOrNull { it.version } ?: 0) + 1
                    val version = SummaryVersion(
                        version = newVersion,
                        recipeId = recipe.id,
                        recipeName = recipe.name,
                        model = result.model,
                        provider = result.providerName,
                        markdown = result.markdown,
                        gist = result.gist,
                        tasks = result.tasks,
                        createdAt = System.currentTimeMillis(),
                        photoIds = current.photos.map { it.id }
                    )
                    latest.copy(
                        recipeId = recipe.id,
                        summary = result.markdown,
                        summaryVersion = newVersion,
                        summaryModel = "${result.model} · ${result.providerName}",
                        summaryProvenance = "${result.recipeName} · ${result.model} · ${result.providerName}",
                        summaryVersions = versions + version,
                        gist = result.gist,
                        tasks = result.tasks,
                        status = RecordingStatus.READY,
                        error = null,
                        backedUpAt = null
                    )
                }
                container.preferences.lastRecipeId = recipe.id
                _notice.value = "Notes saved · ${recipe.name} · v$newVersion"
            } catch (e: Exception) {
                val message = e.message ?: "Summary generation failed."
                container.library.update(current.id) {
                    it.copy(status = RecordingStatus.ERROR, error = message)
                }
                _error.value = message
            } finally {
                _busy.value = null
            }
        }
    }

    fun setRecipe(recipeId: String) {
        val current = recording.value ?: return
        viewModelScope.launch {
            container.library.update(current.id) {
                it.copy(recipeId = recipeId, backedUpAt = null)
            }
            container.preferences.lastRecipeId = recipeId
        }
    }

    fun rename(title: String) {
        val trimmed = title.trim()
        if (trimmed.isBlank()) return
        val current = recording.value ?: return
        viewModelScope.launch {
            container.library.update(current.id) {
                it.copy(title = trimmed, titleSource = "manual", backedUpAt = null)
            }
            _notice.value = "Recording renamed."
        }
    }

    fun renameSpeaker(label: String, name: String) {
        val current = recording.value ?: return
        viewModelScope.launch {
            container.library.update(current.id) { latest ->
                val next = latest.speakers.toMutableMap()
                if (name.isBlank()) next.remove(label) else next[label] = name.trim()
                latest.copy(speakers = next, backedUpAt = null)
            }
        }
    }

    fun selectSummaryVersion(version: Int) {
        val current = recording.value ?: return
        viewModelScope.launch {
            container.library.update(current.id) { latest ->
                val target = latest.effectiveSummaryVersions().firstOrNull { it.version == version }
                    ?: return@update latest
                val modelLine = listOf(target.model, target.provider)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                    .ifBlank { latest.summaryModel.orEmpty() }
                val recipeName = target.recipeName.ifBlank { recipeById(target.recipeId).name }
                val provenance = listOf(recipeName, target.model, target.provider)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                    .ifBlank { latest.summaryProvenance.orEmpty() }
                latest.copy(
                    recipeId = target.recipeId.ifBlank { latest.recipeId },
                    summary = target.markdown,
                    summaryVersion = target.version,
                    summaryModel = modelLine,
                    summaryProvenance = provenance,
                    gist = target.gist,
                    tasks = target.tasks,
                    status = RecordingStatus.READY,
                    error = null,
                    backedUpAt = null
                )
            }
            _notice.value = "Summary v$version is now current."
        }
    }

    fun selectTranscriptVersion(version: Int) {
        val current = recording.value ?: return
        viewModelScope.launch {
            container.library.update(current.id) { latest ->
                val target = latest.effectiveTranscriptVersions().firstOrNull { it.version == version }
                    ?: return@update latest
                latest.copy(
                    transcript = target.segments,
                    transcriptVersion = target.version,
                    transcriptModel = target.model.takeIf { it.isNotBlank() },
                    transcriptProvider = target.provider.takeIf { it.isNotBlank() },
                    status = RecordingStatus.READY,
                    error = null,
                    backedUpAt = null
                )
            }
            _notice.value = "Transcript v$version is now current."
        }
    }

    fun sendChat(question: String) {
        val trimmed = question.trim()
        if (trimmed.isBlank() || _busy.value != null) return
        val current = recording.value ?: return
        val provider = container.providers.firstUsableChat()
        if (provider == null) {
            _error.value = "No AI provider is configured. Add one in Settings first."
            return
        }
        if (current.transcript.isEmpty() && current.summary.isNullOrBlank()) {
            _error.value = "Transcribe the recording before asking questions."
            return
        }
        viewModelScope.launch {
            _busy.value = "chat"
            _error.value = null
            _notice.value = null
            val userMessage = ChatMessage(
                id = Ulid.new(),
                role = "user",
                text = trimmed,
                createdAt = System.currentTimeMillis()
            )
            container.library.update(current.id) {
                it.copy(chat = it.chat + userMessage, backedUpAt = null)
            }
            try {
                val answer = container.aiService.ask(provider, current, trimmed, photoInputs(current))
                val assistantMessage = ChatMessage(
                    id = Ulid.new(),
                    role = "assistant",
                    text = answer,
                    createdAt = System.currentTimeMillis()
                )
                container.library.update(current.id) {
                    it.copy(chat = it.chat + assistantMessage, backedUpAt = null)
                }
            } catch (e: Exception) {
                _error.value = e.message ?: "Could not answer that question."
            } finally {
                _busy.value = null
            }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val current = recording.value ?: return
        viewModelScope.launch {
            container.library.delete(current.id)
            onDeleted()
        }
    }

    fun backup() {
        if (_busy.value != null) return
        val current = recording.value ?: return
        if (!container.nextcloud.config.value.connected) {
            _error.value = "Connect Nextcloud in Settings first."
            return
        }
        viewModelScope.launch {
            _busy.value = "backup"
            _error.value = null
            _notice.value = null
            try {
                val path = container.nextcloud.backup(current)
                _notice.value = "Backed up to $path"
            } catch (e: Exception) {
                _error.value = e.message ?: "Nextcloud backup failed."
            } finally {
                _busy.value = null
            }
        }
    }
}
