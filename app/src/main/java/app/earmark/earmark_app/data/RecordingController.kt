package app.earmark.earmark_app.data

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface RecordingUiState {
    data object Idle : RecordingUiState
    data class Active(
        val id: String,
        val folderName: String,
        val title: String,
        val startedAt: Long,
        val elapsedMs: Long,
        val paused: Boolean,
        val amplitude: Float,
        val amplitudes: List<Float>,
        val earmarks: List<Long>,
        val photoCount: Int = 0
    ) : RecordingUiState

    data class Finishing(val title: String) : RecordingUiState
    data class Saved(val recordingId: String) : RecordingUiState
    data class Failure(val message: String) : RecordingUiState
}

class RecordingController(
    private val context: Context,
    private val library: LibraryRepository
) {
    private val _state = MutableStateFlow<RecordingUiState>(RecordingUiState.Idle)
    val state: StateFlow<RecordingUiState> = _state.asStateFlow()

    private val _photos = MutableStateFlow<List<PhotoAttachment>>(emptyList())
    val photos: StateFlow<List<PhotoAttachment>> = _photos.asStateFlow()

    fun pendingPhotos(): List<PhotoAttachment> = _photos.value

    fun addPhoto(photo: PhotoAttachment) {
        _photos.value = _photos.value + photo
    }

    fun clearPhotos() {
        _photos.value = emptyList()
    }

    fun start() {
        val current = _state.value
        if (current is RecordingUiState.Active || current is RecordingUiState.Finishing) return
        val intent = Intent(context, RecordingService::class.java).apply {
            action = RecordingService.ACTION_START
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun togglePause() {
        val intent = Intent(context, RecordingService::class.java).apply {
            action = RecordingService.ACTION_TOGGLE_PAUSE
        }
        context.startService(intent)
    }

    fun addEarmark() {
        val intent = Intent(context, RecordingService::class.java).apply {
            action = RecordingService.ACTION_EARMARK
        }
        context.startService(intent)
    }

    fun stop() {
        val intent = Intent(context, RecordingService::class.java).apply {
            action = RecordingService.ACTION_STOP
        }
        context.startService(intent)
    }

    fun reset() {
        if (_state.value !is RecordingUiState.Active) {
            _state.value = RecordingUiState.Idle
            clearPhotos()
        }
    }

    internal fun onUpdate(state: RecordingUiState.Active) {
        _state.value = state
    }

    internal fun onFinishing(title: String) {
        _state.value = RecordingUiState.Finishing(title)
    }

    internal fun onSaved(recordingId: String) {
        _state.value = RecordingUiState.Saved(recordingId)
    }

    internal fun onFailure(message: String) {
        _state.value = RecordingUiState.Failure(message)
    }
}
