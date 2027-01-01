package app.chronik.chronik_app.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.chronik.chronik_app.AppContainer
import app.chronik.chronik_app.data.ChatMessage
import app.chronik.chronik_app.data.PhotoInput
import app.chronik.chronik_app.data.Recording
import app.chronik.chronik_app.data.RecordingStatus
import app.chronik.chronik_app.data.SummaryVersion
import app.chronik.chronik_app.data.TranscriptVersion
import app.chronik.chronik_app.data.recipeById
import app.chronik.chronik_app.util.Ulid
import app.chronik.chronik_app.util.TimeFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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
    val busy: StateFlow<String?> = combine(_busy, container.transcriptions.active) { local, active ->
        local ?: if (recordingId in active) "transcribe" else null
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = if (recordingId in container.transcriptions.active.value) "transcribe" else null
    )

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _warning = MutableStateFlow<String?>(null)
    val warning: StateFlow<String?> = _warning.asStateFlow()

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

    fun clearWarning() {
        _warning.value = null
    }

    init {
        viewModelScope.launch {
            container.transcriptions.events.collect { event ->
                if (event.recordingId == recordingId) {
                    if (event.isError) _error.value = event.message else _notice.value = event.message
                }
            }
        }
        if (container.preferences.consumeAutoTranscribe(recordingId)) {
            transcribe()
        }
    }

    fun transcribe() {
        val current = recording.value ?: return
        if (container.transcriptions.isRunning(current.id)) return
        val provider = container.providers.firstUsableTranscription()
        if (provider == null) {
            _error.value = "No speech-to-text provider is configured. Add one with a transcription model in Settings."
            return
        }
        _error.value = null
        _notice.value = null
        container.transcriptions.start(current.id)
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
                val result = container.nextcloud.backup(current)
                if (result.remoteNewer || result.warnings.isNotEmpty()) {
                    _warning.value = buildString {
                        result.warnings.forEach { appendLine(it) }
                        if (result.overwrittenRemoteFiles.isNotEmpty()) {
                            append("Replaced remote files: ")
                            append(result.overwrittenRemoteFiles.take(8).joinToString(", "))
                            if (result.overwrittenRemoteFiles.size > 8) append(" and more")
                        }
                    }.trim()
                    _notice.value = if (result.remoteNewer) "Nothing was uploaded." else null
                } else {
                    _notice.value = if (result.upToDate) {
                        "Already up to date — no files uploaded."
                    } else {
                        "Backed up to ${result.remotePath} · ${result.uploadedFiles} file${if (result.uploadedFiles == 1) "" else "s"} uploaded."
                    }
                }
            } catch (e: Exception) {
                _error.value = e.message ?: "Nextcloud backup failed."
            } finally {
                _busy.value = null
            }
        }
    }
}
