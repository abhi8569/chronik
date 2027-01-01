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
import app.chronik.chronik_app.data.ProviderPresets
import app.chronik.chronik_app.data.ProviderProtocol
import app.chronik.chronik_app.data.newProviderId
import app.chronik.chronik_app.ui.components.ErrorBanner
import app.chronik.chronik_app.ui.components.ModelPickerSheet
import app.chronik.chronik_app.ui.components.SectionLabel
import kotlinx.coroutines.launch

private const val OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1"

@Composable
fun ProviderEditScreen(
    container: AppContainer,
    providerId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    val preset = remember { ProviderPresets.first() }
    val existing = remember(providerId) { container.providers.find(providerId) }
    val finalId = remember(providerId) { providerId ?: newProviderId() }
    var transcriptionEnabled by remember { mutableStateOf(existing?.transcriptionEnabled ?: true) }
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

    fun openRouterConfig(): ProviderConfig = ProviderConfig(
        id = finalId,
        name = "OpenRouter",
        protocol = ProviderProtocol.OPENAI,
        baseUrl = OPENROUTER_BASE_URL,
        chatModel = chatModel,
        transcriptionModel = transcriptionModel,
        transcriptionEnabled = transcriptionEnabled,
        speakerLabels = speakerLabels,
        models = models,
        modelsFetchedAt = existing?.modelsFetchedAt,
        modelsError = fetchError
    )

    fun fetchModelsNow() {
        if (apiKey.isBlank() && !hasExistingKey) {
            fetchError = "Paste your OpenRouter API key first."
            return
        }
        fetching = true
        fetchError = null
        fetchMessage = null
        error = null
        scope.launch {
            try {
                val result = container.aiService.fetchModels(
                    provider = openRouterConfig(),
                    apiKeyOverride = apiKey.trim().ifBlank { null }
                )
                models = result.models
                if (chatModel.isNullOrBlank() || models.none { it.id == chatModel && it.chat }) {
                    chatModel = chooseDefaultChat(models, preset.chatHint)
                }
                if (transcriptionEnabled &&
                    (transcriptionModel.isNullOrBlank() || models.none { it.id == transcriptionModel && it.transcription })
                ) {
                    transcriptionModel = chooseDefaultTranscription(models, preset.transcriptionHint)
                }
                fetchMessage = buildString {
                    append("${result.rawCount} models returned · ")
                    append("${models.count { it.chat }} chat · ")
                    append("${models.count { it.transcription }} transcription")
                    if (result.hiddenCount > 0) append(" · ${result.hiddenCount} hidden")
                    result.note?.let { append("\n$it") }
                }
            } catch (e: Exception) {
                fetchError = e.message ?: "Could not fetch models from OpenRouter."
            } finally {
                fetching = false
            }
        }
    }

    fun save() {
        error = null
        when {
            apiKey.isBlank() && !hasExistingKey -> {
                error = "Add an OpenRouter API key. It is stored in Android Keystore, not in the app's JSON."
                return
            }
            chatModel.isNullOrBlank() -> {
                error = "Fetch models first and choose a chat model."
                return
            }
        }
        val config = openRouterConfig().copy(
            transcriptionModel = if (transcriptionEnabled) transcriptionModel?.trim() else null,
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
                "OpenRouter",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f)
            )
        }

        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("One key for everything", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Chronik uses OpenRouter for chat, summaries, vision, and speech-to-text. Your key stays in Android Keystore and is never exported.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SectionLabel("OpenRouter API key")
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = {
                    Text(
                        if (hasExistingKey) "API key saved — leave blank to keep"
                        else "OpenRouter API key"
                    )
                },
                placeholder = { Text(if (hasExistingKey) "••••••••••••" else "sk-or-v1-…") },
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
                    Text("Create a key at openrouter.ai/keys. Stored in Android Keystore; never logged or included in backups.")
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
                placeholder = "Fetch models to choose a chat model",
                onClick = { pickerTarget = "chat" }
            )

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text("Transcription", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Use OpenRouter's speech-to-text catalogue for recording transcription.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = transcriptionEnabled,
                        onCheckedChange = { transcriptionEnabled = it }
                    )
                }
            }

            if (transcriptionEnabled) {
                SectionLabel("Transcription model")
                ModelField(
                    value = transcriptionModel,
                    placeholder = "Choose a transcription model",
                    supporting = if (transcriptionModel.isNullOrBlank()) "None selected — transcription is disabled" else null,
                    onClick = { pickerTarget = "stt" }
                )
                if (models.isNotEmpty() && models.none { it.transcription }) {
                    Text(
                        "No transcription models were returned. Check the OpenRouter catalogue or pick a custom model ID.",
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

            error?.let { ErrorBanner(it) }

            Button(
                onClick = { save() },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = MaterialTheme.shapes.extraLarge,
                enabled = !saved
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (existing == null) "Save OpenRouter key" else "Save changes")
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    when (pickerTarget) {
        "chat" -> ModelPickerSheet(
            title = "Chat model",
            subtitle = "Selectable from the models OpenRouter returned.",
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
            subtitle = "Only OpenRouter models that can transcribe audio are shown.",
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
