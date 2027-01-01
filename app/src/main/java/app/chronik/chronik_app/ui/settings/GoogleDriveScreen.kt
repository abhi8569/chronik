package app.chronik.chronik_app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chronik.chronik_app.AppContainer
import app.chronik.chronik_app.data.GoogleDriveConfig
import app.chronik.chronik_app.data.GoogleDriveRestoreResult
import app.chronik.chronik_app.data.Recording
import app.chronik.chronik_app.ui.components.ChronikCard
import app.chronik.chronik_app.ui.components.ErrorBanner
import app.chronik.chronik_app.ui.components.SectionLabel
import app.chronik.chronik_app.ui.components.StatusPill
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.launch

@Composable
fun GoogleDriveScreen(
    container: AppContainer,
    config: GoogleDriveConfig,
    recordings: List<Recording>,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var connecting by remember { mutableStateOf(false) }
    var backingUp by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var progressFraction by remember { mutableStateOf(0f) }
    var result by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var failures by remember { mutableStateOf<List<String>>(emptyList()) }
    var warningMessage by remember { mutableStateOf<String?>(null) }

    val signInLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        val data = activityResult.data
        val account = try {
            if (data == null) null
            else GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException::class.java)
        } catch (e: ApiException) {
            error = if (e.statusCode == 12501) "Google sign-in was cancelled."
            else "Google sign-in failed (${e.statusCode}). Check that this APK's SHA-1 is registered for OAuth."
            null
        } catch (e: Exception) {
            error = e.message ?: "Google sign-in failed."
            null
        }
        if (account != null) {
            connecting = true
            error = null
            result = null
            scope.launch {
                try {
                    container.googleDrive.connect(account)
                    result = "Connected to Google Drive as ${account.email.orEmpty()}."
                } catch (e: Exception) {
                    error = e.message ?: "Could not save Google Drive connection."
                } finally {
                    connecting = false
                }
            }
        }
    }

    fun backupAll() {
        if (backingUp || restoring) return
        error = null
        result = null
        failures = emptyList()
        warningMessage = null
        backingUp = true
        progress = "Starting Google Drive backup…"
        progressFraction = 0f
        scope.launch {
            val hasDaybook = container.daybook.hasData()
            if (recordings.isEmpty() && !hasDaybook) {
                result = "There is nothing to back up yet."
                backingUp = false
                progress = ""
                return@launch
            }
            try {
                val outcome = container.googleDrive.backupAll(recordings) { done, total, title ->
                    progressFraction = if (total == 0) 1f else done.toFloat() / total
                    progress = if (done >= total) "Finishing…" else "Backing up ${done + 1} of $total · $title"
                }
                failures = outcome.failures
                if (outcome.warnings.isNotEmpty()) warningMessage = outcome.warnings.joinToString("\n\n")
                if (outcome.failures.isEmpty()) {
                    val parts = mutableListOf<String>()
                    if (outcome.recordingsUploaded > 0) {
                        parts += "Backed up ${outcome.recordingsUploaded} recording${if (outcome.recordingsUploaded == 1) "" else "s"}"
                    }
                    if (outcome.recordingsUpToDate > 0) {
                        parts += "${outcome.recordingsUpToDate} already up to date"
                    }
                    if (outcome.recordingsSkippedRemoteNewer > 0) {
                        parts += "${outcome.recordingsSkippedRemoteNewer} skipped because Google Drive is newer"
                    }
                    if (hasDaybook) {
                        parts += when {
                            outcome.daybookUploaded -> "Daybook uploaded"
                            outcome.daybookUpToDate -> "Daybook up to date"
                            outcome.daybookSkipped -> "Daybook skipped"
                            else -> "Daybook unchanged"
                        }
                    }
                    result = if (parts.isEmpty()) "Nothing needed uploading." else parts.joinToString(" · ") + "."
                } else {
                    error = "Google Drive backup finished with ${outcome.failures.size} failure${if (outcome.failures.size == 1) "" else "s"}."
                }
            } catch (e: Exception) {
                error = e.message ?: "Google Drive backup failed."
            } finally {
                backingUp = false
                progress = ""
            }
        }
    }

    fun restoreAll() {
        if (backingUp || restoring) return
        error = null
        result = null
        failures = emptyList()
        warningMessage = null
        restoring = true
        progress = "Reading Google Drive…"
        progressFraction = 0f
        scope.launch {
            try {
                val outcome = container.googleDrive.restoreAll { done, total, title ->
                    progressFraction = if (total == 0) 1f else done.toFloat() / total
                    progress = if (done >= total) "Finishing…" else "Restoring ${done + 1} of $total · $title"
                }
                failures = outcome.failures
                if (outcome.warnings.isNotEmpty()) warningMessage = outcome.warnings.joinToString("\n\n")
                if (outcome.failures.isNotEmpty()) {
                    error = "Google Drive restore finished with ${outcome.failures.size} failure${if (outcome.failures.size == 1) "" else "s"}."
                }
                result = driveRestoreSummary(outcome)
            } catch (e: Exception) {
                error = e.message ?: "Google Drive restore failed."
            } finally {
                restoring = false
                progress = ""
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = 32.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("Google Drive backup", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        }

        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ChronikCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (config.connected) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Google Drive", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    config.email.ifBlank { "Google account connected" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(text = "Connected")
                        }
                    } else {
                        Text("Connect your Google account", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Use the phone's Google account picker. Chronik creates a visible Chronik folder in Drive and can only see files it creates.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (config.connected) {
                        OutlinedButton(
                            onClick = {
                                error = null
                                result = null
                                scope.launch {
                                    container.googleDrive.disconnect()
                                    result = "Google Drive disconnected."
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Disconnect")
                        }
                    } else {
                        Button(
                            onClick = {
                                error = null
                                result = null
                                connecting = true
                                signInLauncher.launch(container.googleDrive.signInClient().signInIntent)
                            },
                            enabled = !connecting,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = MaterialTheme.shapes.extraLarge
                        ) {
                            if (connecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (connecting) "Connecting…" else "Connect Google Drive")
                        }
                    }
                }
            }

            if (config.connected) {
                SectionLabel("Backup")
                Button(
                    onClick = { backupAll() },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    enabled = !backingUp && !restoring && !connecting
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (backingUp) "Backing up…" else "Back up recordings & Daybook")
                }
                if (backingUp) {
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Text(progress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                SectionLabel("Restore")
                OutlinedButton(
                    onClick = { restoreAll() },
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    enabled = !backingUp && !restoring && !connecting
                ) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (restoring) "Restoring…" else "Restore all from Google Drive")
                }
                if (restoring) {
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Text(progress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "Backups are stored as one Chronik bundle per recording plus daybook.json inside the Chronik folder. Newer local or remote copies are not overwritten without a warning.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            result?.let {
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                        it,
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            error?.let { ErrorBanner(it) }
            if (failures.isNotEmpty()) {
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Failures", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        failures.forEach { line ->
                            Text("• $line", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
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

private fun driveRestoreSummary(outcome: GoogleDriveRestoreResult): String {
    val parts = mutableListOf<String>()
    if (outcome.restoredRecordings > 0) {
        parts += "Restored ${outcome.restoredRecordings} recording${if (outcome.restoredRecordings == 1) "" else "s"}"
        if (outcome.replacedLocalFiles > 0) {
            parts += "${outcome.replacedLocalFiles} local file${if (outcome.replacedLocalFiles == 1) "" else "s"} replaced"
        }
    }
    if (outcome.skippedRecordings > 0) {
        parts += "${outcome.skippedRecordings} skipped because this device is newer"
    }
    outcome.daybookRestored?.takeIf { it.total > 0 }?.let { d ->
        val recapParts = buildList {
            if (d.dayRecaps > 0) add("${d.dayRecaps} day recap${if (d.dayRecaps == 1) "" else "s"}")
            if (d.weekRecaps > 0) add("${d.weekRecaps} week recap${if (d.weekRecaps == 1) "" else "s"}")
            val chats = d.dayChats + d.weekChats
            if (chats > 0) add("$chats Daybook chat${if (chats == 1) "" else "s"}")
        }
        if (recapParts.isNotEmpty()) parts += recapParts.joinToString(", ")
    }
    return if (parts.isEmpty()) {
        "Everything in Google Drive is already up to date."
    } else parts.joinToString(" · ") + "."
}
