package app.chronik.chronik_app.data

import android.content.Context
import app.chronik.chronik_app.util.Ulid
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

class LibraryRepository(private val context: Context) {
    private val store = JsonFileStore<List<Recording>>(
        context,
        "library.json",
        object : TypeToken<List<Recording>>() {}.type,
        { emptyList() }
    )
    private val mutex = Mutex()
    private val _recordings = MutableStateFlow(
        run {
            val initial = store.read()
            val migrated = initial.map { recording ->
                val normalized = normalizeTaskIds(recording)
                if (normalized.updatedAt > 0L) normalized
                else normalized.copy(updatedAt = deriveUpdatedAt(normalized))
            }
            if (migrated != initial) store.write(migrated)
            migrated.sortedByDescending { it.createdAt }
        }
    )
    val recordings: StateFlow<List<Recording>> = _recordings.asStateFlow()

    fun recordingsRoot(): File = File(context.filesDir, "recordings")

    fun recordingDir(folderName: String): File =
        File(recordingsRoot(), folderName)

    fun stagingAudioFile(folderName: String, extension: String): File {
        val dir = File(recordingDir(folderName), "audio")
        dir.mkdirs()
        return File(dir, "recording.$extension")
    }

    fun audioFile(recording: Recording): File {
        val relative = recording.audioFile.ifBlank {
            "recordings/${recording.folderName}/audio/recording.ogg"
        }
        return File(context.filesDir, relative)
    }

    fun photoDir(folderName: String): File =
        File(recordingDir(folderName), "images").apply { mkdirs() }

    fun photoFile(recording: Recording, photo: PhotoAttachment): File =
        File(photoDir(recording.folderName), photo.fileName)

    fun photoFile(folderName: String, fileName: String): File =
        File(photoDir(folderName), fileName)

    fun bundleDir(recording: Recording): File = recordingDir(recording.folderName)

    suspend fun add(recording: Recording) {
        mutex.withLock {
            val normalized = normalizeTaskIds(recording).let {
                if (it.updatedAt > 0L) it else it.copy(updatedAt = deriveUpdatedAt(it))
            }
            val next = (_recordings.value.filterNot { it.id == normalized.id } + normalized)
                .sortedByDescending { it.createdAt }
            store.write(next)
            _recordings.value = next
        }
    }

    suspend fun update(id: String, transform: (Recording) -> Recording): Recording? {
        return mutex.withLock {
            var updated: Recording? = null
            val next = _recordings.value.map { current ->
                if (current.id == id) {
                    val candidate = normalizeTaskIds(transform(current))
                    val contentChanged = candidate.copy(
                        backedUpAt = current.backedUpAt,
                        nextcloudPath = current.nextcloudPath,
                        updatedAt = current.updatedAt
                    ) != current
                    val stamped = when {
                        candidate.updatedAt != current.updatedAt -> candidate
                        contentChanged -> candidate.copy(updatedAt = System.currentTimeMillis())
                        else -> candidate
                    }
                    stamped.also { updated = it }
                } else {
                    current
                }
            }.sortedByDescending { it.createdAt }
            store.write(next)
            _recordings.value = next
            updated
        }
    }

    /** Legacy recordings predate updatedAt; use the newest known content timestamp. */
    private fun deriveUpdatedAt(recording: Recording): Long {
        val contentStamp = maxOf(
            recording.createdAt,
            recording.transcriptVersions.maxOfOrNull { it.createdAt } ?: 0L,
            recording.summaryVersions.maxOfOrNull { it.createdAt } ?: 0L,
            recording.chat.maxOfOrNull { it.createdAt } ?: 0L
        )
        return if (recording.backedUpAt == null) {
            maxOf(contentStamp, System.currentTimeMillis())
        } else {
            maxOf(contentStamp, recording.backedUpAt)
        }
    }

    private fun normalizeTaskIds(recording: Recording): Recording {
        if (recording.tasks.isEmpty()) return recording
        val seen = mutableSetOf<String>()
        var changed = false
        val tasks = recording.tasks.map { task ->
            if (task.id.isNotBlank() && seen.add(task.id)) {
                task
            } else {
                changed = true
                val fresh = Ulid.new()
                seen.add(fresh)
                task.copy(id = fresh)
            }
        }
        return if (changed) recording.copy(tasks = tasks) else recording
    }

    suspend fun delete(id: String) {
        val target = _recordings.value.firstOrNull { it.id == id } ?: return
        mutex.withLock {
            val next = _recordings.value.filterNot { it.id == id }
            store.write(next)
            _recordings.value = next
        }
        recordingDir(target.folderName).deleteRecursively()
    }

    fun find(id: String): Recording? = _recordings.value.firstOrNull { it.id == id }

    fun allTasks(): List<TaskItem> =
        _recordings.value.flatMap { recording ->
            recording.tasks.map { task ->
                task.copy(
                    recordingId = recording.id,
                    recordingTitle = recording.title
                )
            }
        }.sortedWith(compareBy<TaskItem> { it.done }.thenByDescending { it.recordingId })

    companion object {
        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") {
                String.format(Locale.US, "%02x", it)
            }
        }

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { String.format(Locale.US, "%02x", it) }

        fun copyFile(source: File, target: File) {
            target.parentFile?.mkdirs()
            FileOutputStream(target).use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
                out.flush()
                out.fd.sync()
            }
        }
    }
}
