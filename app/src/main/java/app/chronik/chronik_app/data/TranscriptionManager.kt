package app.chronik.chronik_app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class TranscriptionEvent(
    val recordingId: String,
    val message: String,
    val isError: Boolean = false
)

/**
 * Application-scoped transcription runner. A 48-minute meeting can take several
 * minutes; the job must survive leaving the detail screen or rotating the device.
 */
class TranscriptionManager(
    private val library: LibraryRepository,
    private val providers: ProviderRepository,
    private val aiService: AiService,
    private val preferences: PreferencesRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val activeIds = mutableSetOf<String>()
    private val _active = MutableStateFlow<Set<String>>(emptySet())
    val active: StateFlow<Set<String>> = _active.asStateFlow()

    private val _events = MutableSharedFlow<TranscriptionEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<TranscriptionEvent> = _events.asSharedFlow()

    fun isRunning(recordingId: String): Boolean = synchronized(lock) { recordingId in activeIds }

    fun start(recordingId: String): Boolean {
        synchronized(lock) {
            if (recordingId in activeIds) return false
            activeIds += recordingId
            _active.value = activeIds.toSet()
        }
        scope.launch { run(recordingId) }
        return true
    }

    private suspend fun run(recordingId: String) {
        val current = library.recordings.value.firstOrNull { it.id == recordingId }
        if (current == null) {
            finish(recordingId)
            return
        }
        val provider = providers.firstUsableTranscription()
        if (provider == null) {
            val message = "No speech-to-text provider is configured. Add one with a transcription model in Settings."
            library.update(recordingId) {
                it.copy(status = RecordingStatus.ERROR, error = message)
            }
            _events.tryEmit(TranscriptionEvent(recordingId, message, isError = true))
            finish(recordingId)
            return
        }
        library.update(recordingId) {
            it.copy(status = RecordingStatus.TRANSCRIBING, error = null)
        }
        try {
            val audio = library.audioFile(current)
            val result = aiService.transcribe(
                provider = provider,
                audioFile = audio,
                durationMs = current.durationMs,
                identifySpeakers = provider.speakerLabels,
                speakerChatProvider = providers.firstUsableChat()
            )
            library.update(recordingId) { latest ->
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
            if (preferences.autoTitle.value) {
                val latest = library.recordings.value.firstOrNull { it.id == recordingId }
                val chatProvider = providers.firstUsableChat()
                if (latest != null && chatProvider != null && latest.titleSource != "manual") {
                    val title = aiService.generateTitle(chatProvider, latest)
                    if (!title.isNullOrBlank()) {
                        library.update(recordingId) { item ->
                            if (item.titleSource == "manual") item
                            else item.copy(title = title, titleSource = "auto", backedUpAt = null)
                        }
                    }
                }
            }
            val message = buildString {
                append("Transcript saved")
                if (result.model.isNotBlank()) append(" · ${result.model}")
                if (result.speakerCount > 0) {
                    append(" · ${result.speakerCount} speaker${if (result.speakerCount == 1) "" else "s"}")
                }
            }
            _events.tryEmit(TranscriptionEvent(recordingId, message))
        } catch (cancel: CancellationException) {
            // The app process is going away; leave the status as transcribing so a retry is obvious.
            throw cancel
        } catch (error: Exception) {
            val message = error.message?.takeIf { it.isNotBlank() } ?: "Transcription failed."
            library.update(recordingId) {
                it.copy(status = RecordingStatus.ERROR, error = message)
            }
            _events.tryEmit(TranscriptionEvent(recordingId, message, isError = true))
        } finally {
            finish(recordingId)
        }
    }

    private fun finish(recordingId: String) {
        synchronized(lock) {
            activeIds -= recordingId
            _active.value = activeIds.toSet()
        }
    }
}
