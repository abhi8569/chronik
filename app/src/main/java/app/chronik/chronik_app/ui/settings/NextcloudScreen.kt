package app.chronik.chronik_app.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.chronik.chronik_app.AppContainer
import app.chronik.chronik_app.data.DaybookRestoreResult
import app.chronik.chronik_app.data.NextcloudConfig
import app.chronik.chronik_app.data.NextcloudLoginFlow
import app.chronik.chronik_app.data.Recording
import app.chronik.chronik_app.data.RemoteRecording
import app.chronik.chronik_app.ui.components.ChronikCard
import app.chronik.chronik_app.ui.components.ErrorBanner
import app.chronik.chronik_app.ui.components.SectionLabel
import app.chronik.chronik_app.ui.components.StatusPill
import app.chronik.chronik_app.util.TimeFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun NextcloudScreen(
    container: AppContainer,
    config: NextcloudConfig,
    recordings: List<Recording>,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var serverInput by remember { mutableStateOf(config.serverUrl) }
    var folderInput by remember { mutableStateOf(config.folder) }
    var flow by remember { mutableStateOf<NextcloudLoginFlow?>(null) }
    var connecting by remember { mutableStateOf(false) }
    var manualMode by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var appPassword by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var backingUp by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var progressFraction by remember { mutableStateOf(0f) }
    var failures by remember { mutableStateOf<List<String>>(emptyList()) }
    var remoteLoading by remember { mutableStateOf(false) }
    var remoteRecordings by remember { mutableStateOf<List<RemoteRecording>>(emptyList()) }
    var restoring by remember { mutableStateOf(false) }
    var restoreFailures by remember { mutableStateOf<List<String>>(emptyList()) }
    var warningMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(flow) {
        val active = flow ?: return@LaunchedEffect
        connecting = true
        error = null
        val deadline = System.currentTimeMillis() + 5 * 60 * 1000L
        try {
            while (flow != null && System.currentTimeMillis() < deadline) {
                val connected = container.nextcloud.pollLogin(active)
                if (connected != null) {
                    flow = null
                    result = "Connected to ${connected.serverUrl} as ${connected.loginName}."
                    folderInput = connected.folder
                    break
                }
                delay(2000)
            }
            if (flow != null) {
                flow = null
                error = "The Nextcloud sign-in timed out. Try again."
            }
        } catch (e: Exception) {
            flow = null
            error = e.message ?: "Could not finish Nextcloud sign-in."
        } finally {
            connecting = false
        }
    }

    fun beginSso() {
        if (serverInput.isBlank()) {
            error = "Enter your Nextcloud server URL first."
            return
        }
        error = null
        result = null
        scope.launch {
            try {
                val started = container.nextcloud.startLogin(serverInput)
                flow = started
                openBrowser(context, started.loginUrl)
            } catch (e: Exception) {
                error = e.message ?: "Could not start Nextcloud login."
            }
        }
    }

    fun connectManual() {
        if (username.isBlank() || appPassword.isBlank()) {
            error = "Enter your Nextcloud username and app password."
            return
        }
        error = null
        result = null
        scope.launch {
            try {
                val connected = container.nextcloud.connectWithAppPassword(
                    serverInput,
                    username,
                    appPassword
                )
                appPassword = ""
                manualMode = false
                result = "Connected as ${connected.loginName}."
            } catch (e: Exception) {
                error = e.message ?: "Could not connect to Nextcloud."
            }
        }
    }

    fun backupAll() {
        error = null
        result = null
        failures = emptyList()
        backingUp = true
        progressFraction = 0f
        progress = "Starting backup…"
        scope.launch {
            val hasDaybook = container.daybook.hasData()
            if (recordings.isEmpty() && !hasDaybook) {
                result = "There is nothing to back up yet."
                backingUp = false
                progress = ""
                return@launch
            }
            try {
                val outcome = container.nextcloud.backupAll(recordings) { done, total, title ->
                    progressFraction = if (total == 0) 1f else done.toFloat() / total
                    progress = if (done >= total) "Finishing…" else "Backing up ${done + 1} of $total · $title"
                }
                failures = outcome.failures
                if (outcome.warnings.isNotEmpty()) {
                    warningMessage = outcome.warnings.joinToString("\n\n")
                }
                if (outcome.failures.isEmpty()) {
                    val parts = mutableListOf<String>()
                    if (outcome.recordingsUploaded > 0) {
                        parts += "Backed up ${outcome.recordingsUploaded} recording${if (outcome.recordingsUploaded == 1) "" else "s"} (${outcome.filesUploaded} file${if (outcome.filesUploaded == 1) "" else "s"} uploaded)"
                    }
                    if (outcome.recordingsUpToDate > 0) {
                        parts += "${outcome.recordingsUpToDate} already up to date"
                    }
                    if (outcome.recordingsSkippedRemoteNewer > 0) {
                        parts += "${outcome.recordingsSkippedRemoteNewer} skipped because Nextcloud is newer"
                    }
                    if (hasDaybook) {
                        parts += when {
                            outcome.daybookUploaded -> "Daybook uploaded"
                            outcome.daybookUpToDate -> "Daybook up to date"
                            outcome.daybookSkipped -> "Daybook skipped"
                            else -> "Daybook unchanged"
                        }
                    }
                    result = if (parts.isEmpty()) {
                        "Nothing needed uploading."
                    } else {
                        parts.joinToString(" · ") + "."
                    }
                } else {
                    error = "Backup finished with ${outcome.failures.size} failure${if (outcome.failures.size == 1) "" else "s"}."
                }
            } catch (e: Exception) {
                error = e.message ?: "Nextcloud backup failed."
            } finally {
                backingUp = false
                progress = ""
            }
        }
    }

    fun restoreDaybookOnly() {
        if (restoring || backingUp) return
        error = null
        result = null
        restoreFailures = emptyList()
        restoring = true
        progressFraction = 0f
        progress = "Checking Daybook backup…"
        scope.launch {
            try {
                val restored = container.nextcloud.restoreDaybook()
                progressFraction = 1f
                result = when {
                    restored == null -> "No Daybook backup found in ${container.nextcloud.config.value.folder}/."
                    restored.total == 0 -> "Daybook is already up to date."
                    else -> "Restored ${daybookSummary(restored)} from Nextcloud."
                }
            } catch (e: Exception) {
                error = e.message ?: "Daybook restore failed."
            } finally {
                restoring = false
                progress = ""
            }
        }
    }

    fun loadRemote() {
        if (!config.connected) {
            error = "Connect Nextcloud first."
            return
        }
        error = null
        result = null
        restoreFailures = emptyList()
        remoteLoading = true
        remoteRecordings = emptyList()
        scope.launch {
            try {
                val found = container.nextcloud.listRemoteRecordings()
                remoteRecordings = found
                if (found.isEmpty()) {
                    result = "No recordings found in ${container.nextcloud.config.value.folder}/."
                }
            } catch (e: Exception) {
                error = e.message ?: "Could not read recordings from Nextcloud."
            } finally {
                remoteLoading = false
            }
        }
    }

    fun restoreOne(remote: RemoteRecording) {
        if (restoring) return
        error = null
        result = null
        restoreFailures = emptyList()
        warningMessage = null
        restoring = true
        progressFraction = 0f
        progress = "Preparing ${remote.title}…"
        scope.launch {
            try {
                val restored = container.nextcloud.restoreRemoteRecording(remote.folderName) { label ->
                    progress = label
                }
                progressFraction = 1f
                if (restored.warnings.isNotEmpty()) {
                    warningMessage = restored.warnings.joinToString("\n\n")
                }
                result = if (restored.skipped) {
                    "Restore skipped."
                } else {
                    "Restored “${restored.recording.title}” to this device."
                }
                remoteRecordings = runCatching { container.nextcloud.listRemoteRecordings() }
                    .getOrDefault(remoteRecordings)
            } catch (e: Exception) {
                error = e.message ?: "Restore failed."
            } finally {
                restoring = false
                progress = ""
            }
        }
    }

    fun restoreAll() {
        val pending = remoteRecordings.filter { !it.alreadyOnDevice }
        if (restoring) return
        error = null
        result = null
        restoreFailures = emptyList()
        warningMessage = null
        restoring = true
        progressFraction = 0f
        progress = "Starting restore…"
        scope.launch {
            val failed = mutableListOf<String>()
            val warnings = mutableListOf<String>()
            var restoredCount = 0
            var skippedCount = 0
            var replacedCount = 0
            pending.forEachIndexed { index, remote ->
                progressFraction = if (pending.isEmpty()) 0f else index.toFloat() / pending.size
                progress = "Restoring ${index + 1} of ${pending.size} · ${remote.title}"
                try {
                    val outcome = container.nextcloud.restoreRemoteRecording(remote.folderName) { label ->
                        progress = "${index + 1}/${pending.size} · $label"
                    }
                    if (outcome.skipped) {
                        skippedCount++
                    } else {
                        restoredCount++
                        replacedCount += outcome.replacedLocalFiles.size
                    }
                    outcome.warnings.forEach { warnings += "${remote.title}: $it" }
                } catch (e: Exception) {
                    failed += "${remote.title}: ${e.message ?: "Restore failed"}"
                }
            }
            progress = "Restoring Daybook recaps…"
            val daybookRestored = try {
                container.nextcloud.restoreDaybook()
            } catch (e: Exception) {
                failed += "Daybook recaps: ${e.message ?: "Restore failed"}"
                null
            }
            restoreFailures = failed
            progressFraction = 1f
            val daybookText = daybookRestored?.takeIf { it.total > 0 }?.let { daybookSummary(it) }
            if (warnings.isNotEmpty()) warningMessage = warnings.joinToString("\n\n")
            if (failed.isNotEmpty()) restoreFailures = failed
            result = when {
                restoredCount == 0 && skippedCount == 0 && daybookText == null && failed.isEmpty() ->
                    "Everything in ${container.nextcloud.config.value.folder}/ is already on this device."
                else -> buildString {
                    if (restoredCount > 0) {
                        append("Restored $restoredCount recording${if (restoredCount == 1) "" else "s"}")
                        if (replacedCount > 0) {
                            append(" (${replacedCount} local file${if (replacedCount == 1) "" else "s"} replaced)")
                        }
                    }
                    if (skippedCount > 0) {
                        if (isNotEmpty()) append("; ")
                        append("$skippedCount skipped because this device is newer")
                    }
                    if (daybookText != null) {
                        if (isNotEmpty()) append(" and ")
                        append(daybookText)
                    }
                    append(" from Nextcloud.")
                    if (failed.isNotEmpty()) append(" ${failed.size} failed.")
                }
            }
            remoteRecordings = runCatching { container.nextcloud.listRemoteRecordings() }
                .getOrDefault(remoteRecordings)
            restoring = false
            progress = ""
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = 30.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("Nextcloud backup", style = MaterialTheme.typography.headlineSmall)
        }

        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (config.connected) {
                ChronikCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.CloudDone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Connected", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "as ${config.loginName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(text = "SSO / app password")
                        }
                        Text(
                            config.serverUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "Remote root: ${config.davRoot}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                SectionLabel("Backup folder")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = folderInput,
                        onValueChange = { folderInput = it },
                        label = { Text("Folder name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                container.nextcloud.updateFolder(folderInput)
                                result = "Backup folder saved."
                            }
                        },
                        shape = MaterialTheme.shapes.medium
                    ) { Text("Save") }
                }

                Button(
                    onClick = { backupAll() },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    enabled = !backingUp
                ) {
                    if (backingUp) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(if (backingUp) "Backing up…" else "Back up recordings & Daybook")
                }
                if (backingUp) {
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Text(
                        progress,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                SectionLabel("Restore from Nextcloud")
                OutlinedButton(
                    onClick = { loadRemote() },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    enabled = !remoteLoading && !restoring && !backingUp
                ) {
                    if (remoteLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    } else {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(if (remoteLoading) "Reading Nextcloud…" else "Load recordings from Nextcloud")
                }
                OutlinedButton(
                    onClick = { restoreDaybookOnly() },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    enabled = !remoteLoading && !restoring && !backingUp
                ) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Restore day/week recaps")
                }
                Text(
                    "Daybook recaps and their chat threads are saved in ${container.nextcloud.config.value.folder}/daybook.json. “Back up recordings & Daybook” includes them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (remoteRecordings.isNotEmpty()) {
                    val pendingCount = remoteRecordings.count { !it.alreadyOnDevice }
                    Text(
                        "${remoteRecordings.size} recording${if (remoteRecordings.size == 1) "" else "s"} found in ${container.nextcloud.config.value.folder}/" +
                            if (pendingCount > 0) " · $pendingCount not on this device" else " · all already on this device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (pendingCount > 0) {
                        Button(
                            onClick = { restoreAll() },
                            modifier = Modifier.fillMaxWidth().height(54.dp),
                            shape = MaterialTheme.shapes.extraLarge,
                            enabled = !restoring && !backingUp
                        ) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Restore all ($pendingCount)")
                        }
                    }
                    remoteRecordings.forEach { remote ->
                        ChronikCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            remote.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 2
                                        )
                                        Text(
                                            buildString {
                                                append(
                                                    if (remote.createdAt > 0) {
                                                        TimeFormat.dateTime(remote.createdAt)
                                                    } else {
                                                        "Date unknown"
                                                    }
                                                )
                                                if (remote.durationMs > 0) {
                                                    append(" · ${TimeFormat.duration(remote.durationMs)}")
                                                }
                                                if (remote.photoCount > 0) {
                                                    append(" · ${remote.photoCount} photo${if (remote.photoCount == 1) "" else "s"}")
                                                }
                                                if (remote.summaryVersion > 0) {
                                                    append(" · v${remote.summaryVersion} notes")
                                                }
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    if (remote.alreadyOnDevice) {
                                        Column(horizontalAlignment = Alignment.End) {
                                            StatusPill(text = "On device")
                                            TextButton(
                                                onClick = { restoreOne(remote) },
                                                enabled = !restoring && !backingUp
                                            ) { Text("Sync") }
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = { restoreOne(remote) },
                                            enabled = !restoring && !backingUp,
                                            shape = MaterialTheme.shapes.medium
                                        ) { Text("Restore") }
                                    }
                                }
                                Text(
                                    remote.folderName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                if (restoring) {
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Text(
                        progress,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                try {
                                    result = container.nextcloud.testConnection()
                                } catch (e: Exception) {
                                    error = e.message ?: "Nextcloud connection test failed."
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Test")
                    }
                    TextButton(
                        onClick = {
                            scope.launch {
                                container.nextcloud.disconnect()
                                result = "Disconnected. The app password was removed from Keystore."
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Disconnect", color = MaterialTheme.colorScheme.error) }
                }
                Text(
                    "Each recording is uploaded as a self-contained folder with audio, transcript, notes, tasks and manifest.json. The same folder opens on future desktop and iOS readers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Sign in with Nextcloud",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            "Chronik opens your Nextcloud server in the browser. Sign in with SSO or 2FA as usual — Chronik receives a scoped app password, never your password.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                SectionLabel("Server")
                OutlinedTextField(
                    value = serverInput,
                    onValueChange = { serverInput = it },
                    label = { Text("Nextcloud URL") },
                    placeholder = { Text("https://cloud.example") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    supportingText = { Text("Use the root URL. Chronik discovers the WebDAV path after sign-in.") }
                )

                Button(
                    onClick = { beginSso() },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    enabled = !connecting
                ) {
                    if (connecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = null)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(if (connecting) "Waiting for sign-in…" else "Connect with Nextcloud")
                }

                if (connecting && flow != null) {
                    Text(
                        "Approve Chronik in the browser tab, then come back here. This screen keeps checking until Nextcloud confirms.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = {
                        flow = null
                        connecting = false
                        error = "Sign-in cancelled."
                    }) { Text("Cancel sign-in") }
                }

                TextButton(onClick = { manualMode = !manualMode }) {
                    Text(if (manualMode) "Hide app password" else "Use an app password instead")
                }

                if (manualMode) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Nextcloud username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium
                    )
                    OutlinedTextField(
                        value = appPassword,
                        onValueChange = { appPassword = it },
                        label = { Text("App password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        supportingText = { Text("Create one in Nextcloud → Settings → Security → Devices & sessions.") }
                    )
                    OutlinedButton(
                        onClick = { connectManual() },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium
                    ) { Text("Connect with app password") }
                }

                Text(
                    "Manual app password is a fallback for servers where Login Flow v2 is blocked. The password is stored only in Android Keystore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            error?.let { ErrorBanner(it) }
            result?.let {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        it,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            if (failures.isNotEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Backup failures",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        failures.forEach { line ->
                            Text(
                                "• $line",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
            if (restoreFailures.isNotEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Restore failures",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        restoreFailures.forEach { line ->
                            Text(
                                "• $line",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        }
    }

    if (warningMessage != null) {
        AlertDialog(
            onDismissRequest = { warningMessage = null },
            title = { Text("Sync warning") },
            text = { Text(warningMessage.orEmpty()) },
            confirmButton = {
                TextButton(onClick = { warningMessage = null }) { Text("OK") }
            }
        )
    }
}

private fun daybookSummary(restored: DaybookRestoreResult): String {
    val parts = buildList {
        if (restored.dayRecaps > 0) {
            add("${restored.dayRecaps} day recap${if (restored.dayRecaps == 1) "" else "s"}")
        }
        if (restored.weekRecaps > 0) {
            add("${restored.weekRecaps} week recap${if (restored.weekRecaps == 1) "" else "s"}")
        }
        val chats = restored.dayChats + restored.weekChats
        if (chats > 0) add("$chats Daybook chat${if (chats == 1) "" else "s"}")
    }
    return if (parts.isEmpty()) "Daybook recaps" else parts.joinToString(", ")
}

private fun openBrowser(context: Context, url: String) {
    try {
        val customTabs = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
        customTabs.launchUrl(context, Uri.parse(url))
    } catch (_: ActivityNotFoundException) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    } catch (_: Exception) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }
}
