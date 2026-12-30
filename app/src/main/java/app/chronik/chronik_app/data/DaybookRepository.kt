package app.chronik.chronik_app.data

import android.content.Context
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Stores day/week recaps and day/week chat threads. Keys are local date strings
 * (YYYY-MM-DD) for days and the Monday date for weeks.
 */
class DaybookRepository(context: Context) {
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
}
