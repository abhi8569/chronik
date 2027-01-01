package app.chronik.chronik_app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.chronik.chronik_app.BuildConfig
import app.chronik.chronik_app.data.GoogleDriveConfig
import app.chronik.chronik_app.data.NextcloudConfig
import app.chronik.chronik_app.data.ProviderConfig
import app.chronik.chronik_app.ui.components.ChronikCard
import app.chronik.chronik_app.ui.components.ChronikLogo
import app.chronik.chronik_app.ui.components.ProviderBadge
import app.chronik.chronik_app.ui.components.SectionLabel
import app.chronik.chronik_app.ui.components.StatusPill
import app.chronik.chronik_app.ui.theme.Newsreader
import app.chronik.chronik_app.ui.theme.Tangerine

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    providers: List<ProviderConfig>,
    nextcloud: NextcloudConfig,
    googleDrive: GoogleDriveConfig,
    hasProviderKey: (String) -> Boolean,
    autoTranscribe: Boolean,
    autoTitle: Boolean,
    autoDayRecap: Boolean,
    autoWeekRecap: Boolean,
    recordingQuality: String,
    themeMode: String,
    onAutoTranscribe: (Boolean) -> Unit,
    onAutoTitle: (Boolean) -> Unit,
    onAutoDayRecap: (Boolean) -> Unit,
    onAutoWeekRecap: (Boolean) -> Unit,
    onRecordingQuality: (String) -> Unit,
    onThemeMode: (String) -> Unit,
    onThemeModeChanged: (String) -> Unit,
    onAddProvider: () -> Unit,
    onEditProvider: (String) -> Unit,
    onOpenNextcloud: () -> Unit,
    onOpenGoogleDrive: () -> Unit,
    modifier: Modifier = Modifier
) {
    val openRouterProviders = remember(providers) {
        providers.filter { it.baseUrl.contains("openrouter.ai", ignoreCase = true) || it.name.equals("OpenRouter", ignoreCase = true) }
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                "Settings",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                "One local profile. Your keys, your providers, your backup.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel("OpenRouter", modifier = Modifier.weight(1f))
                if (openRouterProviders.isEmpty()) {
                    TextButton(onClick = onAddProvider) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                }
            }
        }

        if (openRouterProviders.isEmpty()) {
            item {
                ChronikCard(onClick = onAddProvider, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Connect OpenRouter", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Paste your OpenRouter API key, fetch models, and pick a chat model. Chronik uses OpenRouter for chat, summaries, vision, and speech-to-text.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "API keys stay in Android Keystore.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }
        } else {
            items(openRouterProviders, key = { it.id }) { provider ->
                ProviderCard(
                    provider = provider,
                    hasKey = hasProviderKey(provider.id),
                    onClick = { onEditProvider(provider.id) }
                )
            }
        }

        item {
            SectionLabel("Backup", modifier = Modifier.padding(top = 14.dp))
        }
        item {
            ChronikCard(onClick = onOpenNextcloud, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .background(
                                if (nextcloud.connected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (nextcloud.connected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = if (nextcloud.connected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (nextcloud.connected) "Nextcloud · ${nextcloud.loginName}" else "Nextcloud backup",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (nextcloud.connected) "Folder: ${nextcloud.folder} · Back up all or single recordings"
                            else "Sign in with Nextcloud (SSO / app password) to back up every bundle",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            ChronikCard(onClick = onOpenGoogleDrive, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .background(
                                if (googleDrive.connected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (googleDrive.connected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = if (googleDrive.connected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (googleDrive.connected) "Google Drive · ${googleDrive.email}" else "Google Drive backup",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (googleDrive.connected) "Folder: Chronik · Back up all or restore"
                            else "Use your phone's Google account to back up bundles and Daybook",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            SectionLabel("Recording", modifier = Modifier.padding(top = 14.dp))
        }
        item {
            ChronikCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Recording quality", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "AAC in M4A (Ogg fallback). Applies to the next recording.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    listOf(
                        Triple("low", "Low", "AAC 32 kbps · 24 kHz — smallest files"),
                        Triple("standard", "Standard", "AAC 64 kbps · 44.1 kHz — recommended"),
                        Triple("high", "High", "AAC 96 kbps · 48 kHz — best detail")
                    ).forEach { (id, label, detail) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onRecordingQuality(id) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = recordingQuality == id, onClick = { onRecordingQuality(id) })
                            Column(modifier = Modifier.padding(start = 4.dp)) {
                                Text(label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            ChronikCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto transcribe", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Start transcription automatically as soon as a recording is saved.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = autoTranscribe, onCheckedChange = onAutoTranscribe)
                }
            }
        }

        item {
            ChronikCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    SettingsToggle(
                        title = "Auto-title recordings",
                        subtitle = "Rename new recordings from their content (maximum 10 words). Manual names are never overwritten.",
                        checked = autoTitle,
                        onCheckedChange = onAutoTitle
                    )
                    SettingsToggle(
                        title = "Auto day recap",
                        subtitle = "Generate a recap for completed days that have recordings. You can always recap manually.",
                        checked = autoDayRecap,
                        onCheckedChange = onAutoDayRecap
                    )
                    SettingsToggle(
                        title = "Auto week recap",
                        subtitle = "Generate one recap per week from your day recaps. You can always recap manually.",
                        checked = autoWeekRecap,
                        onCheckedChange = onAutoWeekRecap
                    )
                }
            }
        }

        item {
            SectionLabel("Appearance", modifier = Modifier.padding(top = 14.dp))
        }
        item {
            ChronikCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Theme", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Paper, pure white, dark or follow the system setting.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.tertiary,
                                MaterialTheme.colorScheme.secondary
                            ).forEach { swatch ->
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .background(swatch, CircleShape)
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("system" to "System", "white" to "White", "dark" to "Dark").forEach { (id, label) ->
                            FilterChip(
                                selected = themeMode == id,
                                onClick = {
                                    onThemeMode(id)
                                    onThemeModeChanged(id)
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }

        item {
            SectionLabel("About", modifier = Modifier.padding(top = 14.dp))
        }
        item {
            ChronikCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    ChronikLogo()
                    Spacer(Modifier.height(10.dp))
                    Text("Chronik ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Personal AI note-taker for long recordings. Android only, API-based AI, no Chronik server and no analytics.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "Export bundles use chronik.bundle/2 with open JSON, Markdown, SRT/VTT and the original audio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderCard(
    provider: ProviderConfig,
    hasKey: Boolean,
    onClick: () -> Unit
) {
    ChronikCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProviderBadge(provider.name)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        provider.name,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (hasKey) StatusPill(text = "Key saved")
                }
                Text(
                    "OpenRouter API",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
                Text(
                    "Chat · ${provider.chatModel ?: "not selected"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Transcribe · ${provider.transcriptionModel ?: if (provider.transcriptionEnabled) "not selected" else "off"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
