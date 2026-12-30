package app.chronik.chronik_app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.chronik.chronik_app.AppContainer
import app.chronik.chronik_app.data.ModelInfo
import app.chronik.chronik_app.data.ProviderConfig
import app.chronik.chronik_app.data.ProviderPreset
import app.chronik.chronik_app.data.ProviderPresets
import app.chronik.chronik_app.data.ProviderProtocol
import app.chronik.chronik_app.data.classifyModels
import app.chronik.chronik_app.data.newProviderId
import app.chronik.chronik_app.data.normalizeBaseUrl
import app.chronik.chronik_app.data.transcriptionAvailable
import app.chronik.chronik_app.ui.components.ErrorBanner
import app.chronik.chronik_app.ui.components.ModelPickerSheet
import app.chronik.chronik_app.ui.components.SectionLabel
import kotlinx.coroutines.launch

@Composable
fun ProviderEditScreen(
    container: AppContainer,
    providerId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    val existing = remember(providerId) { container.providers.find(providerId) }
    val finalId = remember(providerId) { providerId ?: newProviderId() }
    val initialPreset = remember(existing) {
        ProviderPresets.firstOrNull { it.baseUrl == existing?.baseUrl }
    }

    var selectedPresetKey by remember { mutableStateOf(initialPreset?.key) }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var baseUrl by remember { mutableStateOf(existing?.baseUrl ?: "") }
    var protocol by remember { mutableStateOf(existing?.protocol ?: ProviderProtocol.OPENAI) }
    var transcriptionEnabled by remember {
        mutableStateOf(existing?.transcriptionEnabled ?: true)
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

    fun applyPreset(preset: ProviderPreset) {
        selectedPresetKey = preset.key
        name = preset.name
        baseUrl = preset.baseUrl
        protocol = preset.protocol
        transcriptionEnabled = preset.transcriptionEnabled
        models = emptyList()
        chatModel = null
        transcriptionModel = null
        fetchMessage = null
        fetchError = null
        error = null
    }

    fun fetchModelsNow() {
        if (baseUrl.isBlank()) {
            fetchError = "Add a base URL first."
            return
        }
        if (apiKey.isBlank() && !hasExistingKey) {
            fetchError = "Enter an API key to fetch models."
            return
        }
        fetching = true
        fetchError = null
        fetchMessage = null
        error = null
        scope.launch {
            try {
                val temp = ProviderConfig(
                    id = finalId,
                    name = name.ifBlank { "Provider" },
                    protocol = protocol,
                    baseUrl = baseUrl,
                    chatModel = chatModel,
                    transcriptionModel = transcriptionModel,
                    transcriptionEnabled = transcriptionEnabled,
                    speakerLabels = speakerLabels
                )
                val result = container.aiService.fetchModels(
                    provider = temp,
                    apiKeyOverride = apiKey.trim().ifBlank { null }
                )
                models = result.models
                val hint = ProviderPresets.firstOrNull { it.key == selectedPresetKey }
                if (chatModel.isNullOrBlank() || models.none { it.id == chatModel && it.chat }) {
                    chatModel = chooseDefaultChat(models, hint?.chatHint)
                }
                if (transcriptionEnabled &&
                    (transcriptionModel.isNullOrBlank() || models.none { it.id == transcriptionModel && it.transcription })
                ) {
                    transcriptionModel = chooseDefaultTranscription(
                        models,
                        hint?.transcriptionHint
                    )
                }
                fetchMessage = buildString {
                    append("${result.rawCount} models returned · ")
                    append("${models.count { it.chat }} chat · ")
                    append("${models.count { it.transcription }} transcription")
                    if (result.hiddenCount > 0) append(" · ${result.hiddenCount} hidden")
                    result.note?.let { append("\n$it") }
                }
            } catch (e: Exception) {
                fetchError = e.message ?: "Could not fetch models from this provider."
            } finally {
                fetching = false
            }
        }
    }

    fun save() {
        error = null
        val normalized = normalizeBaseUrl(protocol, baseUrl)
        when {
            name.isBlank() -> {
                error = "Give this provider a name."
                return
            }
            normalized.isBlank() -> {
                error = "Add the provider's base URL."
                return
            }
            apiKey.isBlank() && !hasExistingKey -> {
                error = "Add an API key. It is stored in Android Keystore, not in the app's JSON."
                return
            }
            chatModel.isNullOrBlank() -> {
                error = "Choose a chat model. Fetch models first, or enter a custom model ID."
                return
            }
        }
        val config = ProviderConfig(
            id = finalId,
            name = name.trim(),
            protocol = protocol,
            baseUrl = normalized,
            chatModel = chatModel?.trim(),
            transcriptionModel = if (transcriptionEnabled) transcriptionModel?.trim() else null,
            transcriptionEnabled = transcriptionEnabled,
            speakerLabels = speakerLabels,
            models = models,
            modelsFetchedAt = if (models.isNotEmpty()) System.currentTimeMillis() else existing?.modelsFetchedAt,
            modelsError = fetchError
        )
        scope.launch {
            container.providers.upsert(config, apiKey.trim().ifBlank { null })
            saved = true
            onSaved()
        }
    }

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
                if (existing == null) "Add AI provider" else "Edit AI provider",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f)
            )
        }

        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (existing == null) {
                SectionLabel("Start from a preset")
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProviderPresets.forEach { preset ->
                        FilterChip(
                            selected = selectedPresetKey == preset.key,
                            onClick = { applyPreset(preset) },
                            label = { Text(preset.name) }
                        )
                    }
                }
                Text(
                    text = ProviderPresets.firstOrNull { it.key == selectedPresetKey }?.blurb
                        ?: "Choose a preset, or enter any OpenAI-compatible endpoint.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Display name") },
                placeholder = { Text("e.g. OpenAI · work") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium
            )

            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("Base URL") },
                placeholder = { Text("https://api.openai.com/v1") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                supportingText = {
                    Text("OpenAI-compatible endpoints use /chat/completions and /models.")
                }
            )

            SectionLabel("Protocol")
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProviderProtocol.values().forEach { value ->
                    FilterChip(
                        selected = protocol == value,
                        onClick = {
                            protocol = value
                            transcriptionEnabled = transcriptionAvailable(value, baseUrl)
                        },
                        label = { Text(value.label) }
                    )
                }
            }

            SectionLabel("API key")
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = {
                    Text(
                        if (hasExistingKey) "API key saved — leave blank to keep"
                        else "API key (stored securely on device)"
                    )
                },
                placeholder = { Text(if (hasExistingKey) "••••••••••••" else "Paste your provider API key") },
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
                    Text("Stored in Android Keystore. Never exported, logged or written to providers.json.")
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

            SectionLabel("Chat model")
            ModelField(
                value = chatModel,
                placeholder = "Choose a chat model",
                onClick = { pickerTarget = "chat" }
            )
            if (chatModel.isNullOrBlank()) {
                Text(
                    "Fetch models to auto-detect selectable models, or pick “Custom model ID…”.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text("Transcription endpoint", style = MaterialTheme.typography.titleSmall)
                            Text(
                                when (protocol) {
                                    ProviderProtocol.OPENAI -> "Use /audio/transcriptions on this endpoint"
                                    ProviderProtocol.GEMINI -> "Gemini accepts audio directly"
                                    ProviderProtocol.ANTHROPIC -> "Anthropic has no audio transcription endpoint"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = transcriptionEnabled,
                            onCheckedChange = { transcriptionEnabled = it },
                            enabled = protocol != ProviderProtocol.ANTHROPIC
                        )
                    }
                }
            }

            if (transcriptionEnabled && protocol != ProviderProtocol.ANTHROPIC) {
                SectionLabel("Transcription model")
                ModelField(
                    value = transcriptionModel,
                    placeholder = "Choose a transcription model",
                    supporting = if (transcriptionModel.isNullOrBlank()) "None selected — transcription is disabled"
                    else null,
                    onClick = { pickerTarget = "stt" }
                )
                if (models.none { it.transcription } && protocol == ProviderProtocol.OPENAI) {
                    Text(
                        "This provider's model list has no transcription model. Add one below with “Custom model ID…”, or add a second provider for speech-to-text.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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

            if (protocol == ProviderProtocol.OPENAI) {
                Text(
                    "DeepSeek has no transcription endpoint. OpenRouter exposes a separate speech-to-text catalogue, which Chronik fetches with output_modalities=transcription.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                Text(if (existing == null) "Save provider" else "Save changes")
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    when (pickerTarget) {
        "chat" -> ModelPickerSheet(
            title = "Chat model",
            subtitle = "Selectable from the models this provider's API returned.",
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
            subtitle = "Only models that can transcribe audio are shown.",
            models = models.filter { it.transcription },
            selected = transcriptionModel,
            allowNone = true,
            noneLabel = "None (transcription disabled)",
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
        "gpt-4.1", "gpt-5", "gpt-4o", "claude-sonnet", "claude-3",
        "gemini-2.5-flash", "gemini-2.5-pro", "deepseek-chat", "llama-3.3-70b"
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
