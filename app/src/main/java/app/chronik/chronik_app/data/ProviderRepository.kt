package app.chronik.chronik_app.data

import android.content.Context
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    private val mutex = Mutex()
    private val _providers = MutableStateFlow(store.read())
    val providers: StateFlow<List<ProviderConfig>> = _providers.asStateFlow()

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
        }
    }

    fun find(id: String?): ProviderConfig? =
        id?.let { wanted -> _providers.value.firstOrNull { it.id == wanted } }

    private fun ProviderConfig.isOpenRouter(): Boolean =
        baseUrl.contains("openrouter.ai", ignoreCase = true)

    fun firstUsableChat(): ProviderConfig? =
        _providers.value.firstOrNull {
            it.isOpenRouter() &&
                !it.chatModel.isNullOrBlank() &&
                hasApiKey(it.id)
        }

    fun firstUsableTranscription(): ProviderConfig? =
        _providers.value.firstOrNull {
            it.isOpenRouter() &&
                it.transcriptionEnabled &&
                !it.transcriptionModel.isNullOrBlank() &&
                hasApiKey(it.id)
        }

    private fun secretKey(providerId: String) = "provider.$providerId"
}
