package app.chronik.chronik_app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.chronik.chronik_app.AppContainer
import app.chronik.chronik_app.data.ModelInfo
import app.chronik.chronik_app.data.ProviderConfig
import app.chronik.chronik_app.data.ProviderPresets
import app.chronik.chronik_app.data.ProviderProtocol
import app.chronik.chronik_app.data.isOpenRouter
import app.chronik.chronik_app.data.newProviderId
import app.chronik.chronik_app.data.normalizeCustomEndpoint
import app.chronik.chronik_app.data.providerNameForEndpoint
import app.chronik.chronik_app.ui.components.ErrorBanner
import app.chronik.chronik_app.ui.components.ModelPickerSheet
import app.chronik.chronik_app.ui.components.SectionLabel
import app.chronik.chronik_app.ui.components.StatusPill
import kotlinx.coroutines.launch

private const val OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1"

@Composable
fun ProviderEditScreen(
    container: AppContainer,
    capability: String,
    providerId: String?,
    initialBackend: String? = null,
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    val preset = remember { ProviderPresets.first() }
    val existing = remember(providerId) { container.providers.find(providerId) }
    val finalId = remember(providerId) { providerId ?: newProviderId() }
    val isTranscription = capability == "transcription"
    val existingIsOpenRouter = existing?.isOpenRouter() == true
    var backend by remember {
        mutableStateOf(
            when {
                existingIsOpenRouter -> "openrouter"
                existing != null -> "custom"
                initialBackend == "custom" -> "custom"
                else -> "openrouter"
            }
        )
    }
    var protocol by remember {
        mutableStateOf(
            if (isTranscription && existing?.protocol == ProviderProtocol.ANTHROPIC) ProviderProtocol.OPENAI
            else existing?.protocol ?: ProviderProtocol.OPENAI
        )
    }
    var baseUrl by remember {
        mutableStateOf(
            when {
                existingIsOpenRouter -> OPENROUTER_BASE_URL
                existing != null -> existing.baseUrl
                initialBackend == "custom" -> ""
                else -> OPENROUTER_BASE_URL
            }
        )
    }
    var transcriptionEnabled by remember {
        mutableStateOf(
            if (isTranscription) true else existing?.transcriptionEnabled ?: false
        )
    }
    var models by remember { mutableStateOf(existing?.models ?: emptyList()) }
    var chatModel by remember { mutableStateOf(existing?.chatModel) }
    var transcriptionModel by remember { mutableStateOf(existing?.transcriptionModel) }
    var speakerLabels by remember { mutableStateOf(existing?.speakerLabels ?: true) }
    var apiKey by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var hasExistingKey by remember {
        mutableStateOf(providerId != null && container.providers.hasApiKey(providerId))
    }
    var fetching by remember { mutableStateOf(false) }
    var fetchMessage by remember { mutableStateOf<String?>(null) }
    var fetchError by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pickerTarget by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun isOpenRouterBackend(): Boolean = backend == "openrouter"

    fun normalizedEndpoint(): String =
        if (isOpenRouterBackend()) OPENROUTER_BASE_URL
        else normalizeCustomEndpoint(baseUrl, protocol)

    fun endpointIsValid(): Boolean {
        if (isOpenRouterBackend()) return true
        val endpoint = normalizedEndpoint()
        return (endpoint.startsWith("http://") || endpoint.startsWith("https://")) &&
            endpoint.substringAfter("://").substringBefore("/").isNotBlank()
    }

    fun currentConfig(): ProviderConfig {
        val openRouter = isOpenRouterBackend()
        val endpoint = normalizedEndpoint()
        return ProviderConfig(
            id = finalId,
            name = if (openRouter) "OpenRouter" else providerNameForEndpoint(endpoint, protocol),
            protocol = if (openRouter) ProviderProtocol.OPENAI else protocol,
            baseUrl = endpoint,
            chatModel = chatModel?.trim(),
            transcriptionModel = transcriptionModel?.trim(),
            transcriptionEnabled = if (openRouter) true else isTranscription,
            speakerLabels = speakerLabels,
            models = models,
            modelsFetchedAt = existing?.modelsFetchedAt,
            modelsError = fetchError,
            role = if (openRouter) "both" else capability
        )
    }

    fun switchBackend(next: String) {
        if (existing != null || backend == next) return
        backend = next
        protocol = ProviderProtocol.OPENAI
        models = emptyList()
        chatModel = null
        transcriptionModel = null
        fetchMessage = null
        fetchError = null
        error = null
        if (next == "openrouter") {
            baseUrl = OPENROUTER_BASE_URL
            transcriptionEnabled = true
        } else {
            baseUrl = ""
            transcriptionEnabled = isTranscription
        }
    }

    fun fetchModelsNow() {
        if (apiKey.isBlank() && !hasExistingKey) {
            fetchError = if (isOpenRouterBackend()) "Paste your OpenRouter API key first."
            else "Enter the endpoint's API key first."
            return
        }
        if (!endpointIsValid()) {
            fetchError = "Enter a valid endpoint URL, for example https://api.example.com/v1."
            return
        }
        fetching = true
        fetchError = null
        fetchMessage = null
        error = null
        scope.launch {
            try {
                val openRouter = isOpenRouterBackend()
                val result = container.aiService.fetchModels(
                    provider = currentConfig().copy(
                        modelsFetchedAt = null,
                        modelsError = null
                    ),
                    apiKeyOverride = apiKey.trim().ifBlank { null }
                )
                models = result.models
                if (openRouter) {
                    if (chatModel.isNullOrBlank() || models.none { it.id == chatModel && it.chat }) {
                        chatModel = chooseDefaultChat(models, preset.chatHint)
                    }
                    if (transcriptionModel.isNullOrBlank() ||
                        models.none { it.id == transcriptionModel && it.transcription }
                    ) {
                        transcriptionModel = chooseDefaultTranscription(models, preset.transcriptionHint)
                    }
                } else if (capability == "chat") {
                    if (chatModel.isNullOrBlank() || models.none { it.id == chatModel && it.chat }) {
                        chatModel = chooseDefaultChat(models, null)
                    }
                } else if (transcriptionModel.isNullOrBlank() ||
                    models.none { it.id == transcriptionModel && it.transcription }
                ) {
                    transcriptionModel = chooseDefaultTranscription(models, null)
                }
                fetchMessage = buildString {
                    append("${result.rawCount} models returned · ")
                    append("${models.count { it.chat }} chat · ")
                    append("${models.count { it.transcription }} transcription")
                    if (result.hiddenCount > 0) append(" · ${result.hiddenCount} hidden")
                    result.note?.let { append("\n$it") }
                }
            } catch (e: Exception) {
                val target = if (isOpenRouterBackend()) "OpenRouter" else "the custom endpoint"
                fetchError = e.message ?: "Could not fetch models from $target."
            } finally {
                fetching = false
            }
        }
    }

    fun save() {
        error = null
        val openRouter = isOpenRouterBackend()
        when {
            apiKey.isBlank() && !hasExistingKey -> {
                error = if (openRouter) {
                    "Add an OpenRouter API key. It is stored in Android Keystore, not in the app's JSON."
                } else {
                    "Add the endpoint's API key. It is stored in Android Keystore, not in the app's JSON."
                }
                return
            }
            !openRouter && !endpointIsValid() -> {
                error = "Enter a valid endpoint URL, for example https://api.example.com/v1."
                return
            }
            capability == "chat" && chatModel.isNullOrBlank() -> {
                error = "Fetch models first and choose a chat/vision model."
                return
            }
            capability == "transcription" && transcriptionModel.isNullOrBlank() -> {
                error = "Fetch models first and choose a transcription model."
                return
            }
        }
        val config = currentConfig().copy(
            chatModel = if (capability == "chat" || openRouter) chatModel?.trim() else existing?.chatModel,
            transcriptionModel = when {
                openRouter -> transcriptionModel?.trim()
                capability == "transcription" -> transcriptionModel?.trim()
                else -> existing?.transcriptionModel
            },
            speakerLabels = if (capability == "transcription" || openRouter) speakerLabels
            else existing?.speakerLabels ?: true,
            modelsFetchedAt = if (models.isNotEmpty()) System.currentTimeMillis() else existing?.modelsFetchedAt,
            modelsError = fetchError
        )
        scope.launch {
            container.providers.upsert(config, apiKey.trim().ifBlank { null })
            container.providers.setActive(capability, finalId)
            saved = true
            onSaved()
        }
    }

    val openRouter = isOpenRouterBackend()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = 28.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                if (capability == "chat") "Chat & vision endpoint" else "Transcription endpoint",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f)
            )
        }

        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionLabel("Provider")
            if (existing == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = backend == "openrouter",
                        onClick = { switchBackend("openrouter") },
                        label = { Text("OpenRouter") }
                    )
                    FilterChip(
                        selected = backend == "custom",
                        onClick = { switchBackend("custom") },
                        label = { Text("Custom endpoint") }
                    )
                }
            } else {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Text(
                        if (openRouter) "OpenRouter" else "Custom endpoint · ${providerNameForEndpoint(existing.baseUrl, existing.protocol)}",
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (!openRouter) {
                SectionLabel("Endpoint URL")
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Endpoint") },
                    placeholder = { Text("https://api.example.com/v1") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    supportingText = {
                        Text(
                            if (capability == "chat") {
                                "Base URL or full path. /chat/completions is trimmed automatically."
                            } else {
                                "Base URL or full path. /audio/transcriptions is trimmed automatically."
                            }
                        )
                    }
                )

                SectionLabel("Protocol")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val options = if (isTranscription) {
                        listOf(ProviderProtocol.OPENAI, ProviderProtocol.GEMINI)
                    } else {
                        listOf(ProviderProtocol.OPENAI, ProviderProtocol.ANTHROPIC, ProviderProtocol.GEMINI)
                    }
                    options.forEach { option ->
                        FilterChip(
                            selected = protocol == option,
                            onClick = {
                                if (protocol != option) {
                                    protocol = option
                                    models = emptyList()
                                    fetchMessage = null
                                    fetchError = null
                                }
                            },
                            label = { Text(option.label) }
                        )
                    }
                }
                if (isTranscription && protocol == ProviderProtocol.OPENAI) {
                    Text(
                        "Uses /audio/transcriptions on your endpoint, matching OpenAI-compatible servers such as LiteLLM, vLLM, Whisper servers and hosted gateways.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel(
                    if (openRouter) "OpenRouter API key" else "API key",
                    modifier = Modifier.weight(1f)
                )
                if (hasExistingKey) StatusPill(text = "Key saved")
            }
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = {
                    Text(
                        if (hasExistingKey) "API key saved — leave blank to keep"
                        else if (openRouter) "OpenRouter API key"
                        else "API key"
                    )
                },
                placeholder = {
                    Text(
                        if (hasExistingKey) "••••••••••••"
                        else if (openRouter) "sk-or-v1-…" else "sk-…"
                    )
                },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None
                else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showKey) "Hide API key" else "Show API key"
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                supportingText = {
                    Text(
                        if (openRouter) "Create a key at openrouter.ai/keys. Stored in Android Keystore; never logged or included in backups."
                        else "Stored in Android Keystore; never logged or included in backups or exports."
                    )
                }
            )

            SectionLabel("Models")
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { fetchModelsNow() },
                    enabled = !fetching,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    if (fetching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(if (fetching) "Fetching…" else "Fetch models")
                }
                Text(
                    "${models.size} cached",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            fetchMessage?.let {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        it,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            fetchError?.let { ErrorBanner(it) }

            if (capability == "chat") {
                SectionLabel("Chat & vision model")
                ModelField(
                    value = chatModel,
                    placeholder = "Fetch models to choose a chat model",
                    supporting = if (chatModel.isNullOrBlank()) "Required for chat, summaries, recipes and vision." else null,
                    onClick = { pickerTarget = "chat" }
                )
                if (models.isNotEmpty() && models.none { it.chat }) {
                    Text(
                        "No chat models were returned. Check the endpoint's /models response or pick a custom model ID.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    if (openRouter) "Use OpenRouter's speech-to-text catalogue for recording transcription."
                    else "Send recording audio to this endpoint for speech-to-text.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SectionLabel("Transcription model")
                ModelField(
                    value = transcriptionModel,
                    placeholder = "Fetch models to choose a transcription model",
                    supporting = if (transcriptionModel.isNullOrBlank()) "Required for recording transcription." else null,
                    onClick = { pickerTarget = "stt" }
                )
                if (models.isNotEmpty() && models.none { it.transcription }) {
                    Text(
                        "No transcription models were returned. Check the endpoint or pick a custom model ID.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text("Speaker identification", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Use provider diarization when available, otherwise ask the chat model to label speaker turns.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = speakerLabels,
                            onCheckedChange = { speakerLabels = it }
                        )
                    }
                }
            }

            error?.let { ErrorBanner(it) }

            Button(
                onClick = { save() },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = MaterialTheme.shapes.extraLarge,
                enabled = !saved
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (existing == null) {
                        if (capability == "chat") "Save chat & vision provider" else "Save transcription provider"
                    } else "Save changes"
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    when (pickerTarget) {
        "chat" -> ModelPickerSheet(
            title = "Chat & vision model",
            subtitle = if (openRouter) "Selectable from the chat models OpenRouter returned."
            else "Models returned by your custom endpoint. You can also enter a custom model ID.",
            models = models.filter { it.chat },
            selected = chatModel,
            allowNone = false,
            onSelect = {
                chatModel = it
                error = null
            },
            onDismiss = { pickerTarget = null }
        )

        "stt" -> ModelPickerSheet(
            title = "Transcription model",
            subtitle = if (openRouter) "Transcription models from OpenRouter's speech-to-text catalogue."
            else "Models returned by your custom endpoint. You can also enter a custom model ID.",
            models = models.filter { it.transcription },
            selected = transcriptionModel,
            allowNone = false,
            onSelect = { transcriptionModel = it },
            onDismiss = { pickerTarget = null }
        )
    }
}

@Composable
private fun ModelField(
    value: String?,
    placeholder: String,
    onClick: () -> Unit,
    supporting: String? = null
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Api,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = value ?: placeholder,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = if (value != null) FontFamily.Monospace
                        else MaterialTheme.typography.bodyMedium.fontFamily
                    ),
                    color = if (value != null) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (supporting != null) {
                    Text(
                        supporting,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Choose model")
        }
    }
}

private fun chooseDefaultChat(models: List<ModelInfo>, hint: String?): String? {
    val chats = models.filter { it.chat }
    if (chats.isEmpty()) return null
    if (!hint.isNullOrBlank()) {
        chats.firstOrNull { it.id.equals(hint, ignoreCase = true) }?.let { return it.id }
        chats.firstOrNull { it.id.contains(hint, ignoreCase = true) }?.let { return it.id }
    }
    val preferred = listOf(
        "gpt-4.1", "gpt-5", "gpt-4o", "claude-sonnet", "gemini-2.5-flash",
        "deepseek", "llama-3.3-70b"
    )
    preferred.forEach { needle ->
        chats.firstOrNull { it.id.contains(needle, ignoreCase = true) }?.let { return it.id }
    }
    return chats.first().id
}

private fun chooseDefaultTranscription(models: List<ModelInfo>, hint: String?): String? {
    val stt = models.filter { it.transcription }
    if (stt.isEmpty()) return null
    if (!hint.isNullOrBlank()) {
        stt.firstOrNull { it.id.equals(hint, ignoreCase = true) }?.let { return it.id }
        stt.firstOrNull { it.id.contains(hint, ignoreCase = true) }?.let { return it.id }
    }
    stt.firstOrNull { it.diarization }?.let { return it.id }
    return stt.first().id
}
