package app.chronik.chronik_app.data

import android.content.Context
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ProviderSelection(
    val chatProviderId: String? = null,
    val transcriptionProviderId: String? = null
)

class ProviderRepository(
    context: Context,
    private val secrets: SecretStore
) {
    private val store = JsonFileStore<List<ProviderConfig>>(
        context,
        "providers.json",
        object : TypeToken<List<ProviderConfig>>() {}.type,
        { emptyList() }
    )
    private val selectionStore = JsonFileStore<ProviderSelection>(
        context,
        "provider_selection.json",
        ProviderSelection::class.java,
        { ProviderSelection() }
    )
    private val mutex = Mutex()
    private val _providers = MutableStateFlow(store.read())
    val providers: StateFlow<List<ProviderConfig>> = _providers.asStateFlow()

    private val _selection = MutableStateFlow(selectionStore.read())
    val selection: StateFlow<ProviderSelection> = _selection.asStateFlow()

    fun apiKey(providerId: String): String? = secrets.get(secretKey(providerId))

    fun hasApiKey(providerId: String): Boolean = !apiKey(providerId).isNullOrBlank()

    suspend fun upsert(config: ProviderConfig, apiKey: String?) {
        if (!apiKey.isNullOrBlank()) {
            secrets.put(secretKey(config.id), apiKey.trim())
        }
        mutex.withLock {
            val next = _providers.value.filterNot { it.id == config.id } + config
            store.write(next)
            _providers.value = next
        }
    }

    suspend fun update(id: String, transform: (ProviderConfig) -> ProviderConfig): ProviderConfig? {
        var updated: ProviderConfig? = null
        mutex.withLock {
            val next = _providers.value.map {
                if (it.id == id) transform(it).also { result -> updated = result } else it
            }
            store.write(next)
            _providers.value = next
        }
        return updated
    }

    suspend fun delete(id: String) {
        secrets.delete(secretKey(id))
        mutex.withLock {
            val next = _providers.value.filterNot { it.id == id }
            store.write(next)
            _providers.value = next
            val current = _selection.value
            val updatedSelection = current.copy(
                chatProviderId = current.chatProviderId?.takeUnless { it == id },
                transcriptionProviderId = current.transcriptionProviderId?.takeUnless { it == id }
            )
            if (updatedSelection != current) {
                selectionStore.write(updatedSelection)
                _selection.value = updatedSelection
            }
        }
    }

    fun find(id: String?): ProviderConfig? =
        id?.let { wanted -> _providers.value.firstOrNull { it.id == wanted } }

    suspend fun setActive(capability: String, providerId: String) {
        val current = _selection.value
        val next = when (capability) {
            "chat" -> current.copy(chatProviderId = providerId)
            "transcription" -> current.copy(transcriptionProviderId = providerId)
            else -> current.copy(chatProviderId = providerId, transcriptionProviderId = providerId)
        }
        if (next != current) {
            selectionStore.write(next)
            _selection.value = next
        }
    }

    suspend fun clearActive(capability: String) {
        val current = _selection.value
        val next = when (capability) {
            "chat" -> current.copy(chatProviderId = null)
            "transcription" -> current.copy(transcriptionProviderId = null)
            else -> ProviderSelection()
        }
        if (next != current) {
            selectionStore.write(next)
            _selection.value = next
        }
    }

    fun firstUsableChat(): ProviderConfig? {
        val selected = _selection.value.chatProviderId?.let { id ->
            _providers.value.firstOrNull { provider ->
                provider.id == id && !provider.chatModel.isNullOrBlank() && hasApiKey(provider.id)
            }
        }
        if (selected != null) return selected
        return _providers.value.firstOrNull {
            it.isOpenRouter() && !it.chatModel.isNullOrBlank() && hasApiKey(it.id)
        }
    }

    fun firstUsableTranscription(): ProviderConfig? {
        val selected = _selection.value.transcriptionProviderId?.let { id ->
            _providers.value.firstOrNull { provider ->
                provider.id == id &&
                    provider.transcriptionEnabled &&
                    !provider.transcriptionModel.isNullOrBlank() &&
                    hasApiKey(provider.id)
            }
        }
        if (selected != null) return selected
        return _providers.value.firstOrNull {
            it.isOpenRouter() &&
                it.transcriptionEnabled &&
                !it.transcriptionModel.isNullOrBlank() &&
                hasApiKey(it.id)
        }
    }

    private fun secretKey(providerId: String) = "provider.$providerId"
}
