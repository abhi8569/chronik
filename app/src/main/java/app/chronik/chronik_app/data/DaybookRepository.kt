package app.chronik.chronik_app.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class DaybookBackup(
    val format: String = DaybookRepository.BACKUP_FORMAT,
    val savedAt: Long = 0L,
    val dayRecaps: Map<String, DaybookRecap> = emptyMap(),
    val weekRecaps: Map<String, DaybookRecap> = emptyMap(),
    val dayChats: Map<String, List<ChatMessage>> = emptyMap(),
    val weekChats: Map<String, List<ChatMessage>> = emptyMap()
)

data class DaybookRestoreResult(
    val dayRecaps: Int = 0,
    val weekRecaps: Int = 0,
    val dayChats: Int = 0,
    val weekChats: Int = 0
) {
    val total: Int get() = dayRecaps + weekRecaps + dayChats + weekChats
}

private val daybookGson = Gson()

internal fun parseDaybookBackup(json: String): DaybookBackup {
    val backup = try {
        daybookGson.fromJson(json, DaybookBackup::class.java)
    } catch (error: Exception) {
        throw IllegalArgumentException("The Daybook backup is not valid JSON.")
    } ?: throw IllegalArgumentException("The Daybook backup is empty.")
    val format: String? = backup.format
    if (format == null || !format.startsWith("chronik.daybook/")) {
        throw IllegalArgumentException("This is not a Chronik Daybook backup.")
    }
    return backup
}

internal fun sameDaybookContent(left: DaybookBackup, right: DaybookBackup): Boolean =
    left.dayRecaps == right.dayRecaps &&
        left.weekRecaps == right.weekRecaps &&
        left.dayChats == right.dayChats &&
        left.weekChats == right.weekChats

/**
 * Pure merge used by restore: newer recaps win per date/week; chats are unioned
 * by message id so restoring never deletes local turns.
 */
internal fun mergeDaybookBackup(
    localDayRecaps: Map<String, DaybookRecap>,
    localWeekRecaps: Map<String, DaybookRecap>,
    localDayChats: Map<String, List<ChatMessage>>,
    localWeekChats: Map<String, List<ChatMessage>>,
    incoming: DaybookBackup
): DaybookMergeResult {
    fun mergeRecaps(
        local: Map<String, DaybookRecap>,
        remote: Map<String, DaybookRecap>
    ): Pair<Map<String, DaybookRecap>, Int> {
        val merged = local.toMutableMap()
        var changes = 0
        remote.forEach { (key, recap) ->
            val current = merged[key]
            if (current == null || recap.createdAt > current.createdAt) {
                merged[key] = recap.copy(key = recap.key.ifBlank { key })
                changes++
            }
        }
        return merged to changes
    }

    fun keyFor(message: ChatMessage): String = message.id.ifBlank {
        "${message.role}:${message.createdAt}:${message.text.hashCode()}"
    }

    fun mergeChats(
        local: Map<String, List<ChatMessage>>,
        remote: Map<String, List<ChatMessage>>
    ): Pair<Map<String, List<ChatMessage>>, Int> {
        val merged = local.toMutableMap()
        var changes = 0
        remote.forEach { (key, remoteMessages) ->
            val existing = merged[key].orEmpty()
            if (existing.isEmpty()) {
                if (remoteMessages.isNotEmpty()) {
                    merged[key] = remoteMessages
                    changes++
                }
            } else if (remoteMessages.isNotEmpty()) {
                val byId = LinkedHashMap<String, ChatMessage>()
                (existing + remoteMessages).forEach { message ->
                    byId.putIfAbsent(keyFor(message), message)
                }
                val combined = byId.values.sortedBy { it.createdAt }
                if (combined != existing) {
                    merged[key] = combined
                    changes++
                }
            }
        }
        return merged to changes
    }

    val (dayRecaps, dayRecapChanges) = mergeRecaps(localDayRecaps, incoming.dayRecaps)
    val (weekRecaps, weekRecapChanges) = mergeRecaps(localWeekRecaps, incoming.weekRecaps)
    val (dayChats, dayChatChanges) = mergeChats(localDayChats, incoming.dayChats)
    val (weekChats, weekChatChanges) = mergeChats(localWeekChats, incoming.weekChats)
    return DaybookMergeResult(
        dayRecaps = dayRecaps,
        weekRecaps = weekRecaps,
        dayChats = dayChats,
        weekChats = weekChats,
        result = DaybookRestoreResult(
            dayRecaps = dayRecapChanges,
            weekRecaps = weekRecapChanges,
            dayChats = dayChatChanges,
            weekChats = weekChatChanges
        )
    )
}

data class DaybookMergeResult(
    val dayRecaps: Map<String, DaybookRecap>,
    val weekRecaps: Map<String, DaybookRecap>,
    val dayChats: Map<String, List<ChatMessage>>,
    val weekChats: Map<String, List<ChatMessage>>,
    val result: DaybookRestoreResult
)

/**
 * Stores day/week recaps and day/week chat threads. Keys are local date strings
 * (YYYY-MM-DD) for days and the Monday date for weeks.
 */
class DaybookRepository(context: Context) {
    private val gson = Gson()
    private val recapType = object : TypeToken<Map<String, DaybookRecap>>() {}.type
    private val chatType = object : TypeToken<Map<String, List<ChatMessage>>>() {}.type
    private val dayRecapStore = JsonFileStore<Map<String, DaybookRecap>>(
        context, "day_recaps.json", recapType, { emptyMap() }
    )
    private val weekRecapStore = JsonFileStore<Map<String, DaybookRecap>>(
        context, "week_recaps.json", recapType, { emptyMap() }
    )
    private val dayChatStore = JsonFileStore<Map<String, List<ChatMessage>>>(
        context, "day_chats.json", chatType, { emptyMap() }
    )
    private val weekChatStore = JsonFileStore<Map<String, List<ChatMessage>>>(
        context, "week_chats.json", chatType, { emptyMap() }
    )
    private val mutex = Mutex()
    private val _dayRecaps = MutableStateFlow(dayRecapStore.read())
    val dayRecaps: StateFlow<Map<String, DaybookRecap>> = _dayRecaps.asStateFlow()
    private val _weekRecaps = MutableStateFlow(weekRecapStore.read())
    val weekRecaps: StateFlow<Map<String, DaybookRecap>> = _weekRecaps.asStateFlow()
    private val _dayChats = MutableStateFlow(dayChatStore.read())
    val dayChats: StateFlow<Map<String, List<ChatMessage>>> = _dayChats.asStateFlow()
    private val _weekChats = MutableStateFlow(weekChatStore.read())
    val weekChats: StateFlow<Map<String, List<ChatMessage>>> = _weekChats.asStateFlow()

    suspend fun saveDayRecap(key: String, recap: DaybookRecap) = mutex.withLock {
        val next = dayRecapStore.read().toMutableMap().apply { put(key, recap) }
        dayRecapStore.write(next)
        _dayRecaps.value = next
    }

    suspend fun saveWeekRecap(key: String, recap: DaybookRecap) = mutex.withLock {
        val next = weekRecapStore.read().toMutableMap().apply { put(key, recap) }
        weekRecapStore.write(next)
        _weekRecaps.value = next
    }

    suspend fun saveDayChat(key: String, messages: List<ChatMessage>) = mutex.withLock {
        val next = dayChatStore.read().toMutableMap().apply { put(key, messages) }
        dayChatStore.write(next)
        _dayChats.value = next
    }

    suspend fun saveWeekChat(key: String, messages: List<ChatMessage>) = mutex.withLock {
        val next = weekChatStore.read().toMutableMap().apply { put(key, messages) }
        weekChatStore.write(next)
        _weekChats.value = next
    }

    suspend fun hasData(): Boolean = mutex.withLock {
        dayRecapStore.read().isNotEmpty() ||
            weekRecapStore.read().isNotEmpty() ||
            dayChatStore.read().any { it.value.isNotEmpty() } ||
            weekChatStore.read().any { it.value.isNotEmpty() }
    }

    private fun snapshotLocked(): DaybookBackup = DaybookBackup(
        format = BACKUP_FORMAT,
        savedAt = System.currentTimeMillis(),
        dayRecaps = dayRecapStore.read(),
        weekRecaps = weekRecapStore.read(),
        dayChats = dayChatStore.read().filterValues { it.isNotEmpty() },
        weekChats = weekChatStore.read().filterValues { it.isNotEmpty() }
    )

    /** Complete Daybook payload for Nextcloud backup. Recaps and chats only; no keys or secrets. */
    suspend fun backupJson(): String = mutex.withLock {
        gson.toJson(snapshotLocked())
    }

    /**
     * Returns the payload to upload and whether its content differs from remote.
     * savedAt is deliberately ignored so an unchanged Daybook causes no upload.
     */
    suspend fun backupJsonIfChanged(remoteJson: String?): Pair<String, Boolean> = mutex.withLock {
        val local = snapshotLocked()
        val remote = remoteJson?.let { parseDaybookBackup(it) }
        val changed = remote == null || !sameDaybookContent(local, remote)
        gson.toJson(local) to changed
    }

    /**
     * Merge a backup into local Daybook data. Newer recaps win per day/week;
     * local and remote chat turns are combined by message id so restoring on a
     * phone with existing recaps never deletes local conversations.
     */
    suspend fun restoreBackupJson(json: String): DaybookRestoreResult = mutex.withLock {
        val backup = parseDaybookBackup(json)
        val merged = mergeDaybookBackup(
            localDayRecaps = dayRecapStore.read(),
            localWeekRecaps = weekRecapStore.read(),
            localDayChats = dayChatStore.read(),
            localWeekChats = weekChatStore.read(),
            incoming = backup
        )
        if (merged.result.dayRecaps > 0) {
            dayRecapStore.write(merged.dayRecaps)
            _dayRecaps.value = merged.dayRecaps
        }
        if (merged.result.weekRecaps > 0) {
            weekRecapStore.write(merged.weekRecaps)
            _weekRecaps.value = merged.weekRecaps
        }
        if (merged.result.dayChats > 0) {
            dayChatStore.write(merged.dayChats)
            _dayChats.value = merged.dayChats
        }
        if (merged.result.weekChats > 0) {
            weekChatStore.write(merged.weekChats)
            _weekChats.value = merged.weekChats
        }
        merged.result
    }

    companion object {
        const val BACKUP_FORMAT = "chronik.daybook/1"
    }
}
