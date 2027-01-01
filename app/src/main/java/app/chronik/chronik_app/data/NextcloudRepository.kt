package app.chronik.chronik_app.data

import android.content.Context
import android.util.Xml
import app.chronik.chronik_app.util.Ulid
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.IOException
import java.io.StringReader
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class NextcloudException(message: String, val statusCode: Int? = null) : Exception(message)

data class NextcloudLoginFlow(
    val serverUrl: String,
    val loginUrl: String,
    val pollEndpoint: String,
    val pollToken: String
)

data class RemoteRecording(
    val folderName: String,
    val title: String,
    val createdAt: Long,
    val durationMs: Long,
    val photoCount: Int,
    val summaryVersion: Int,
    val transcriptVersion: Int,
    val alreadyOnDevice: Boolean
)

data class BackupResult(
    val remotePath: String,
    val uploadedFiles: Int = 0,
    val overwrittenRemoteFiles: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val upToDate: Boolean = false,
    val remoteNewer: Boolean = false
)

data class RestoreResult(
    val recording: Recording,
    val replacedLocalFiles: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val skipped: Boolean = false
)

data class DaybookBackupOutcome(
    val uploaded: Boolean = false,
    val upToDate: Boolean = false,
    val mergedRemoteItems: Int = 0,
    val warnings: List<String> = emptyList()
)

data class BackupAllResult(
    val failures: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val filesUploaded: Int = 0,
    val recordingsUploaded: Int = 0,
    val recordingsUpToDate: Int = 0,
    val recordingsSkippedRemoteNewer: Int = 0,
    val daybookUploaded: Boolean = false,
    val daybookUpToDate: Boolean = false,
    val daybookSkipped: Boolean = false
)

private data class DavEntry(
    val href: String,
    val name: String,
    val collection: Boolean,
    val size: Long,
    val lastModified: String
)

private data class DavSession(
    val id: String = "",
    val title: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val durationMs: Long = 0L,
    val recipeId: String = "meeting",
    val transcriptVersion: Int = 0,
    val summaryVersion: Int = 0,
    val transcriptModel: String? = null,
    val transcriptProvider: String? = null,
    val audio: String = "",
    val marks: List<Long> = emptyList(),
    val photoCount: Int = 0,
    val transcriptVersions: Int = 0,
    val summaryVersions: Int = 0
)

class NextcloudRepository(
    private val context: Context,
    private val secrets: SecretStore,
    private val exporter: BundleExporter,
    private val library: LibraryRepository,
    private val daybook: DaybookRepository,
    private val client: OkHttpClient = defaultClient()
) {
    private val gson = Gson()
    private val store = JsonFileStore<NextcloudConfig>(
        context,
        "nextcloud.json",
        NextcloudConfig::class.java,
        { NextcloudConfig() }
    )
    private val _config = MutableStateFlow(store.read())
    val config: StateFlow<NextcloudConfig> = _config.asStateFlow()

    suspend fun startLogin(rawServerUrl: String): NextcloudLoginFlow = withContext(Dispatchers.IO) {
        val serverUrl = normalizeServerUrl(rawServerUrl)
        if (serverUrl.isBlank()) throw NextcloudException("Enter your Nextcloud server URL first.")
        val endpoints = listOf(
            "$serverUrl/index.php/login/v2",
            "$serverUrl/login/v2"
        )
        var lastError: NextcloudException? = null
        for (endpoint in endpoints) {
            try {
                val request = Request.Builder()
                    .url(endpoint)
                    .header("User-Agent", USER_AGENT)
                    .post(ByteArray(0).toRequestBody(null))
                    .build()
                val body = execute(request)
                val root = JsonParser.parseString(body).asJsonObject
                val poll = root.getAsJsonObject("poll")
                    ?: throw NextcloudException("Nextcloud returned an unexpected login response.")
                val login = root.get("login")?.asString
                    ?: throw NextcloudException("Nextcloud did not return a login URL.")
                return@withContext NextcloudLoginFlow(
                    serverUrl = serverUrl,
                    loginUrl = login,
                    pollEndpoint = poll.get("endpoint").asString,
                    pollToken = poll.get("token").asString
                )
            } catch (error: NextcloudException) {
                lastError = error
                if (error.statusCode !in listOf(404, 405)) throw error
            }
        }
        throw lastError ?: NextcloudException("Nextcloud Login Flow is not available on this server.")
    }

    /**
     * Returns null while the user is still completing the browser/SSO step.
     */
    suspend fun pollLogin(flow: NextcloudLoginFlow): NextcloudConfig? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(flow.pollEndpoint)
            .header("User-Agent", USER_AGENT)
            .post(
                FormBody.Builder()
                    .add("token", flow.pollToken)
                    .build()
            )
            .build()
        val response = try {
            client.newCall(request).execute()
        } catch (error: IOException) {
            throw NextcloudException(networkMessage(error))
        }
        response.use {
            if (it.code == 404) return@withContext null
            val body = it.body?.string().orEmpty()
            if (!it.isSuccessful) {
                throw NextcloudException(friendlyError(it.code, body), it.code)
            }
            val root = JsonParser.parseString(body).asJsonObject
            val server = root.get("server")?.asString
                ?: throw NextcloudException("Nextcloud login response is missing the server URL.")
            val loginName = root.get("loginName")?.asString
                ?: throw NextcloudException("Nextcloud login response is missing the account name.")
            val appPassword = root.get("appPassword")?.asString
                ?: throw NextcloudException("Nextcloud did not return an app password.")
            saveConnected(server, loginName, appPassword)
        }
    }

    suspend fun connectWithAppPassword(
        rawServerUrl: String,
        loginName: String,
        appPassword: String
    ): NextcloudConfig = withContext(Dispatchers.IO) {
        val serverUrl = normalizeServerUrl(rawServerUrl)
        if (serverUrl.isBlank()) throw NextcloudException("Enter your Nextcloud server URL first.")
        if (loginName.isBlank()) throw NextcloudException("Enter your Nextcloud username.")
        if (appPassword.isBlank()) throw NextcloudException("Enter the Nextcloud app password.")
        val candidate = NextcloudConfig(
            serverUrl = serverUrl,
            loginName = loginName.trim(),
            folder = "Chronik",
            connected = true
        )
        val request = Request.Builder()
            .url(candidate.davRoot)
            .header("Authorization", basicAuth(candidate.loginName, appPassword.trim()))
            .header("User-Agent", USER_AGENT)
            .method("PROPFIND", null)
            .header("Depth", "0")
            .build()
        val body = execute(request, candidate)
        if (body.isBlank()) {
            // Some servers return an empty 207. The status check is enough.
        }
        saveConnected(serverUrl, loginName.trim(), appPassword.trim())
    }

    suspend fun testConnection(): String = withContext(Dispatchers.IO) {
        val current = requireConnected()
        val request = Request.Builder()
            .url(current.davRoot)
            .header("Authorization", basicAuth(current.loginName, requirePassword()))
            .header("User-Agent", USER_AGENT)
            .method("PROPFIND", null)
            .header("Depth", "0")
            .build()
        execute(request, current)
        "Connected to ${current.serverUrl} as ${current.loginName}"
    }

    suspend fun disconnect() {
        secrets.delete(SECRET_KEY)
        val reset = NextcloudConfig(folder = "Chronik")
        store.write(reset)
        _config.value = reset
    }

    suspend fun updateFolder(folder: String) {
        val current = _config.value
        val clean = folder.trim().trim('/').ifBlank { "Chronik" }
        val next = current.copy(folder = clean)
        store.write(next)
        _config.value = next
    }

    suspend fun backup(recording: Recording): BackupResult = withContext(Dispatchers.IO) {
        val current = requireConnected()
        val password = requirePassword()
        val stagingRoot = File(context.cacheDir, "nextcloud-staging")
        val bundle = exporter.exportFolder(recording, stagingRoot)
        try {
            val baseSegments = current.folder.split('/').filter { it.isNotBlank() }
            val remotePrefix = baseSegments + recording.folderName
            val remotePath = remotePrefix.joinToString("/")
            val remoteManifest = try {
                fetchText(current, password, remotePrefix + "manifest.json")
            } catch (error: NextcloudException) {
                if (error.statusCode == 404) null else throw error
            }
            val remoteHashes = manifestHashes(remoteManifest)
            val remoteUpdatedAt = manifestUpdatedAt(remoteManifest)
            if (remoteManifest != null && remoteUpdatedAt > recording.updatedAt + SYNC_TOLERANCE_MS) {
                // This device holds an older copy than Nextcloud. Do not overwrite it.
                return@withContext BackupResult(
                    remotePath = remotePath,
                    upToDate = false,
                    remoteNewer = true,
                    warnings = listOf(
                        "Nextcloud has a newer version of this recording. Nothing was uploaded. " +
                            "Restore from Nextcloud first, or keep this device's copy as a separate bundle."
                    )
                )
            }

            val localHashes = manifestHashes(File(bundle, "manifest.json").takeIf { it.exists() }?.readText())
            val upload = bundle.walkTopDown()
                .filter { it.isFile && it.name != "manifest.json" }
                .filter { file ->
                    val relative = file.relativeTo(bundle).path.replace('\\', '/')
                    remoteHashes[relative] != localHashes[relative]
                }
                .toList()
            if (upload.isEmpty() && remoteManifest != null) {
                library.update(recording.id) {
                    it.copy(nextcloudPath = remotePath, backedUpAt = System.currentTimeMillis())
                }
                return@withContext BackupResult(remotePath = remotePath, upToDate = true)
            }

            val relativePaths = upload.map { it.relativeTo(bundle).path.replace('\\', '/') }
            val overwritten = relativePaths.filter { it in remoteHashes }
            val ensured = mutableSetOf<String>()
            if (remoteManifest == null) {
                ensureCollections(current, password, baseSegments, ensured)
                ensureCollections(current, password, remotePrefix, ensured)
            }
            // Only create folders that changed files actually need.
            relativePaths
                .map { it.substringBeforeLast('/', "") }
                .filter { it.isNotBlank() }
                .distinct()
                .forEach { directory ->
                    ensureCollections(
                        current,
                        password,
                        remotePrefix + directory.split('/'),
                        ensured
                    )
                }
            val gate = Semaphore(4)
            coroutineScope {
                upload.map { file ->
                    async(Dispatchers.IO) {
                        gate.withPermit {
                            val relative = file.relativeTo(bundle).path.replace('\\', '/')
                            putFile(
                                current,
                                password,
                                remotePrefix + relative.split('/'),
                                file
                            )
                        }
                    }
                }.awaitAll()
            }
            // Upload the manifest last so an interrupted backup never describes
            // files that were not uploaded yet.
            val manifestFile = File(bundle, "manifest.json")
            if (manifestFile.exists()) {
                putFile(current, password, remotePrefix + "manifest.json", manifestFile)
            }
            library.update(recording.id) {
                it.copy(
                    nextcloudPath = remotePath,
                    backedUpAt = System.currentTimeMillis()
                )
            }
            BackupResult(
                remotePath = remotePath,
                uploadedFiles = upload.size,
                overwrittenRemoteFiles = overwritten,
                warnings = if (overwritten.isNotEmpty()) {
                    listOf("Replaced ${overwritten.size} existing Nextcloud file${if (overwritten.size == 1) "" else "s"} with this device's newer version.")
                } else emptyList()
            )
        } catch (error: NextcloudException) {
            throw error
        } catch (error: IOException) {
            throw NextcloudException(networkMessage(error))
        } finally {
            bundle.deleteRecursively()
        }
    }

    /**
     * Upload the Daybook JSON at the root of the configured backup folder.
     * If a remote Daybook exists it is merged into local first, so a device with
     * old data can never replace newer remote recaps or chats.
     */
    suspend fun backupDaybook(): DaybookBackupOutcome = withContext(Dispatchers.IO) {
        if (!daybook.hasData()) return@withContext DaybookBackupOutcome()
        val current = requireConnected()
        val password = requirePassword()
        val baseSegments = current.folder.split('/').filter { it.isNotBlank() }
        val staging = File(context.cacheDir, "nextcloud-daybook.json")
        try {
            val remoteJson = try {
                fetchText(current, password, baseSegments + DAYBOOK_FILE)
            } catch (error: NextcloudException) {
                if (error.statusCode == 404) null else throw error
            }
            var mergedRemoteItems = 0
            if (remoteJson != null) {
                mergedRemoteItems = try {
                    daybook.restoreBackupJson(remoteJson).total
                } catch (error: IllegalArgumentException) {
                    return@withContext DaybookBackupOutcome(
                        warnings = listOf(
                            "The remote Daybook backup could not be read; it was left untouched. Nothing was uploaded."
                        )
                    )
                }
            }
            val (json, changed) = try {
                daybook.backupJsonIfChanged(remoteJson)
            } catch (error: IllegalArgumentException) {
                return@withContext DaybookBackupOutcome(
                    warnings = listOf(
                        "The remote Daybook backup could not be read; it was left untouched. Nothing was uploaded."
                    )
                )
            }
            val warnings = buildList {
                if (mergedRemoteItems > 0) {
                    add("Merged $mergedRemoteItems newer Daybook item${if (mergedRemoteItems == 1) "" else "s"} from Nextcloud into this device before uploading.")
                }
                if (remoteJson != null && changed) {
                    add("The remote Daybook was replaced with the merged copy; newer local recaps and chats take precedence.")
                }
            }
            if (!changed) {
                return@withContext DaybookBackupOutcome(
                    uploaded = false,
                    upToDate = true,
                    mergedRemoteItems = mergedRemoteItems,
                    warnings = warnings
                )
            }
            staging.writeText(json)
            ensureCollections(current, password, baseSegments, mutableSetOf())
            putFile(current, password, baseSegments + DAYBOOK_FILE, staging)
            DaybookBackupOutcome(
                uploaded = true,
                mergedRemoteItems = mergedRemoteItems,
                warnings = warnings
            )
        } catch (error: NextcloudException) {
            throw error
        } catch (error: IOException) {
            throw NextcloudException(networkMessage(error))
        } finally {
            staging.delete()
        }
    }

    /**
     * Download and merge the Daybook backup from Nextcloud. Returns null when
     * the folder has no Daybook backup yet.
     */
    suspend fun restoreDaybook(): DaybookRestoreResult? = withContext(Dispatchers.IO) {
        val current = requireConnected()
        val password = requirePassword()
        val baseSegments = current.folder.split('/').filter { it.isNotBlank() }
        try {
            val json = try {
                fetchText(current, password, baseSegments + DAYBOOK_FILE)
            } catch (error: NextcloudException) {
                if (error.statusCode == 404) return@withContext null else throw error
            }
            try {
                daybook.restoreBackupJson(json)
            } catch (error: IllegalArgumentException) {
                throw NextcloudException(error.message ?: "The Daybook backup could not be restored.")
            }
        } catch (error: NextcloudException) {
            throw error
        } catch (error: IOException) {
            throw NextcloudException(networkMessage(error))
        }
    }

    suspend fun backupAll(
        recordings: List<Recording>,
        onProgress: (done: Int, total: Int, title: String) -> Unit
    ): BackupAllResult = withContext(Dispatchers.IO) {
        requireConnected()
        val failures = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        var filesUploaded = 0
        var recordingsUploaded = 0
        var recordingsUpToDate = 0
        var recordingsSkippedRemoteNewer = 0
        var daybookUploaded = false
        var daybookUpToDate = false
        var daybookSkipped = false
        val includesDaybook = daybook.hasData()
        val total = recordings.size + if (includesDaybook) 1 else 0
        recordings.forEachIndexed { index, recording ->
            onProgress(index, total, recording.title)
            try {
                val result = backup(recording)
                if (result.remoteNewer) {
                    recordingsSkippedRemoteNewer++
                } else if (result.upToDate) {
                    recordingsUpToDate++
                } else {
                    recordingsUploaded++
                    filesUploaded += result.uploadedFiles
                }
                result.warnings.forEach { warnings += "${recording.title}: $it" }
            } catch (error: Exception) {
                failures += "${recording.title}: ${error.message ?: "Backup failed"}"
            }
        }
        if (includesDaybook) {
            onProgress(recordings.size, total, "Daybook recaps")
            try {
                val outcome = backupDaybook()
                if (outcome.uploaded) daybookUploaded = true
                else if (outcome.upToDate) daybookUpToDate = true
                else daybookSkipped = true
                outcome.warnings.forEach { warnings += "Daybook: $it" }
            } catch (error: Exception) {
                failures += "Daybook recaps: ${error.message ?: "Backup failed"}"
            }
        }
        onProgress(total, total, "Done")
        BackupAllResult(
            failures = failures,
            warnings = warnings,
            filesUploaded = filesUploaded,
            recordingsUploaded = recordingsUploaded,
            recordingsUpToDate = recordingsUpToDate,
            recordingsSkippedRemoteNewer = recordingsSkippedRemoteNewer,
            daybookUploaded = daybookUploaded,
            daybookUpToDate = daybookUpToDate,
            daybookSkipped = daybookSkipped
        )
    }

    suspend fun listRemoteRecordings(): List<RemoteRecording> = withContext(Dispatchers.IO) {
        val current = requireConnected()
        val password = requirePassword()
        val baseSegments = current.folder.split('/').filter { it.isNotBlank() }
        try {
            val entries = propfind(current, password, baseSegments)
            entries
                .filter { entry ->
                    entry.collection && isSafeName(entry.name) && !entry.name.startsWith(".")
                }
                .mapNotNull { entry ->
                    val session = try {
                        fetchDavSession(current, password, baseSegments + entry.name)
                    } catch (_: NextcloudException) {
                        null
                    } ?: return@mapNotNull null
                    val existing = library.recordings.value.any { local ->
                        local.folderName == entry.name ||
                            (session.id.isNotBlank() && local.id == session.id)
                    }
                    RemoteRecording(
                        folderName = entry.name,
                        title = session.title.ifBlank { entry.name },
                        createdAt = session.createdAt,
                        durationMs = session.durationMs,
                        photoCount = session.photoCount,
                        summaryVersion = session.summaryVersion,
                        transcriptVersion = session.transcriptVersion,
                        alreadyOnDevice = existing
                    )
                }
                .sortedByDescending { it.createdAt }
        } catch (error: NextcloudException) {
            throw error
        } catch (error: IOException) {
            throw NextcloudException(networkMessage(error))
        }
    }

    suspend fun restoreRemoteRecording(
        remoteFolderName: String,
        onProgress: (String) -> Unit
    ): RestoreResult = withContext(Dispatchers.IO) {
        val current = requireConnected()
        val password = requirePassword()
        val baseSegments = current.folder.split('/').filter { it.isNotBlank() }
        val remoteSegments = baseSegments + remoteFolderName
        val remoteManifest = try {
            fetchText(current, password, remoteSegments + "manifest.json")
        } catch (error: NextcloudException) {
            if (error.statusCode == 404) null else throw error
        }
        val remoteHashes = manifestHashes(remoteManifest)
        val session = fetchDavSession(current, password, remoteSegments)
        val remoteUpdatedAt = maxOf(manifestUpdatedAt(remoteManifest), session?.updatedAt ?: 0L)
        val existing = library.recordings.value.firstOrNull { local ->
            local.folderName == remoteFolderName ||
                (session?.id?.isNotBlank() == true && local.id == session.id)
        }
        if (existing != null) {
            val localTarget = library.recordingDir(existing.folderName)
            val sameRevisionConflict = remoteUpdatedAt > 0L &&
                existing.updatedAt > 0L &&
                kotlin.math.abs(existing.updatedAt - remoteUpdatedAt) <= SYNC_TOLERANCE_MS &&
                remoteHashes.any { (relative, hash) ->
                    val local = File(localTarget, relative)
                    local.exists() && !sha256(local).equals(hash, ignoreCase = true)
                }
            if (remoteUpdatedAt == 0L || existing.updatedAt > remoteUpdatedAt + SYNC_TOLERANCE_MS || sameRevisionConflict) {
                return@withContext RestoreResult(
                    recording = existing,
                    skipped = true,
                    warnings = listOf(
                        if (remoteUpdatedAt == 0L) {
                            "Nextcloud has no revision timestamp for this recording; the local copy was left untouched to avoid replacing newer data."
                        } else {
                            "This device's copy is newer than Nextcloud; restore was skipped to avoid replacing local changes. Back up this device instead."
                        }
                    )
                )
            }
        }
        val staging: File?
        val target: File
        val localFolder: String
        if (existing != null) {
            staging = null
            localFolder = existing.folderName
            target = library.recordingDir(localFolder)
            target.mkdirs()
        } else {
            staging = File(
                context.cacheDir,
                "nextcloud-restore-${remoteFolderName.hashCode()}-${System.currentTimeMillis()}"
            )
            if (staging.exists()) staging.deleteRecursively()
            staging.mkdirs()
            var proposed = remoteFolderName
            var suffix = 2
            while (library.recordingDir(proposed).exists()) {
                proposed = "${remoteFolderName}_restored${suffix++}"
            }
            localFolder = proposed
            target = library.recordingDir(localFolder)
            target.parentFile?.mkdirs()
        }
        try {
            val downloadRoot = staging ?: target
            val replaced = downloadFolder(
                current,
                password,
                remoteSegments,
                downloadRoot,
                onProgress,
                remoteHashes
            )
            if (staging != null) {
                staging.copyRecursively(target, overwrite = true)
            }
            val imported = buildRecordingFromBundle(
                root = target,
                remoteFolderName = remoteFolderName,
                remotePath = remoteSegments.joinToString("/"),
                baseSegments = baseSegments
            )
            val audioName = imported.audioFile.substringAfterLast('/')
            val finalRecording = imported.copy(
                id = existing?.id ?: imported.id,
                folderName = localFolder,
                audioFile = if (audioName.isNotBlank()) {
                    "recordings/$localFolder/audio/$audioName"
                } else {
                    ""
                },
                nextcloudPath = remoteSegments.joinToString("/"),
                backedUpAt = System.currentTimeMillis(),
                updatedAt = if (imported.updatedAt > 0L) imported.updatedAt else remoteUpdatedAt,
                status = RecordingStatus.READY,
                error = null
            )
            library.add(finalRecording)
            RestoreResult(
                recording = finalRecording,
                replacedLocalFiles = replaced,
                warnings = if (replaced.isNotEmpty()) {
                    listOf("Replaced ${replaced.size} existing local file${if (replaced.size == 1) "" else "s"} with the Nextcloud version.")
                } else emptyList()
            )
        } catch (error: NextcloudException) {
            throw error
        } catch (error: IOException) {
            throw NextcloudException(networkMessage(error))
        } catch (error: Exception) {
            throw NextcloudException("Could not restore this recording. ${error.message ?: "The bundle may be incomplete."}")
        } finally {
            staging?.deleteRecursively()
        }
    }

    /** Import an already-extracted bundle folder (used by the Google Drive backend). */
    suspend fun importLocalBundle(
        root: File,
        folderName: String,
        remoteLabel: String = "",
        preferredId: String? = null
    ): Recording = withContext(Dispatchers.IO) {
        val imported = buildRecordingFromBundle(root, folderName, remoteLabel, emptyList())
        val audioName = imported.audioFile.substringAfterLast('/')
        val finalRecording = imported.copy(
            id = preferredId ?: imported.id,
            folderName = folderName,
            audioFile = if (audioName.isNotBlank()) "recordings/$folderName/audio/$audioName" else "",
            nextcloudPath = null,
            backedUpAt = null
        )
        library.add(finalRecording)
        finalRecording
    }

    private suspend fun fetchDavSession(
        current: NextcloudConfig,
        password: String,
        folderSegments: List<String>
    ): DavSession? {
        val text = try {
            fetchText(current, password, folderSegments + "session.json")
        } catch (error: NextcloudException) {
            if (error.statusCode == 404) return null
            throw error
        }
        return parseSession(text)
    }

    private fun parseSession(text: String): DavSession {
        val obj = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
            ?: return DavSession()
        return DavSession(
            id = obj.text("id").orEmpty(),
            title = obj.text("title").orEmpty(),
            createdAt = obj.long("createdAt", "created_at", "startedAt", "started_at") ?: 0L,
            updatedAt = obj.long("updatedAt", "updated_at") ?: 0L,
            durationMs = obj.long("durationMs", "duration_ms") ?: 0L,
            recipeId = obj.text("recipeId", "recipe_id") ?: "meeting",
            transcriptVersion = obj.int("transcriptVersion", "transcript_version") ?: 0,
            summaryVersion = obj.int("summaryVersion", "summary_version") ?: 0,
            transcriptModel = obj.text("transcriptModel", "transcript_model"),
            transcriptProvider = obj.text("transcriptProvider", "transcript_provider"),
            audio = obj.text("audio").orEmpty(),
            marks = obj.longArray("marks"),
            photoCount = obj.int("photos", "photoCount", "photo_count") ?: 0,
            transcriptVersions = obj.int("transcriptVersions", "transcript_versions") ?: 0,
            summaryVersions = obj.int("summaryVersions", "summary_versions") ?: 0
        )
    }

    private suspend fun propfind(
        current: NextcloudConfig,
        password: String,
        segments: List<String>
    ): List<DavEntry> {
        val url = current.davRoot + encodePath(segments.joinToString("/")) + "/"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", basicAuth(current.loginName, password))
            .header("User-Agent", USER_AGENT)
            .header("Depth", "1")
            .method("PROPFIND", PROPFIND_BODY.toRequestBody(XML_MEDIA))
            .build()
        val response = try {
            client.newCall(request).execute()
        } catch (error: IOException) {
            throw NextcloudException(networkMessage(error))
        }
        response.use {
            val body = it.body?.string().orEmpty()
            if (!it.isSuccessful) throw NextcloudException(friendlyError(it.code, body), it.code)
            return parseDavEntries(body, davPath(url))
        }
    }

    private fun parseDavEntries(xml: String, selfPath: String): List<DavEntry> {
        val entries = mutableListOf<DavEntry>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xml))
            var event = parser.eventType
            var inResponse = false
            var href = ""
            var collection = false
            var size = 0L
            var modified = ""
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name.substringAfter(':').lowercase()) {
                        "response" -> {
                            inResponse = true
                            href = ""
                            collection = false
                            size = 0L
                            modified = ""
                        }
                        "href" -> if (inResponse) href = parser.nextText().trim()
                        "collection" -> if (inResponse) collection = true
                        "getcontentlength" -> if (inResponse) {
                            size = parser.nextText().trim().toLongOrNull() ?: 0L
                        }
                        "getlastmodified" -> if (inResponse) modified = parser.nextText().trim()
                    }
                } else if (
                    event == XmlPullParser.END_TAG &&
                    parser.name.substringAfter(':').equals("response", ignoreCase = true)
                ) {
                    if (inResponse && href.isNotBlank()) {
                        val path = hrefPath(href).trimEnd('/')
                        if (path != selfPath) {
                            val name = decodeDavelName(href)
                            if (name.isNotBlank()) {
                                entries += DavEntry(href, name, collection, size, modified)
                            }
                        }
                    }
                    inResponse = false
                }
                event = parser.next()
            }
        } catch (_: Exception) {
            // Treat a malformed listing as empty; callers surface a clear restore error.
        }
        return entries
    }

    private data class RemoteFile(
        val relative: String,
        val segments: List<String>
    )

    private suspend fun downloadFolder(
        current: NextcloudConfig,
        password: String,
        segments: List<String>,
        targetDir: File,
        onProgress: (String) -> Unit,
        remoteHashes: Map<String, String> = emptyMap()
    ): List<String> {
        val files = mutableListOf<RemoteFile>()
        collectRemoteFiles(current, password, segments, "", 0, files)
        val changed = files.filter { remote ->
            val local = File(targetDir, remote.relative)
            !isLocalFileCurrent(local, remote.relative, remoteHashes)
        }
        if (changed.isEmpty()) {
            onProgress("Already up to date")
            return emptyList()
        }
        val replaced = changed.map { it.relative }.filter { relative ->
            val local = File(targetDir, relative)
            local.exists() && local.length() > 0L
        }
        changed.forEach { File(targetDir, it.relative).parentFile?.mkdirs() }
        onProgress("Downloading ${changed.size} file${if (changed.size == 1) "" else "s"}")
        val gate = Semaphore(6)
        coroutineScope {
            changed.map { remote ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        downloadFile(
                            current,
                            password,
                            remote.segments,
                            File(targetDir, remote.relative)
                        )
                    }
                }
            }.awaitAll()
        }
        return replaced
    }

    private suspend fun collectRemoteFiles(
        current: NextcloudConfig,
        password: String,
        segments: List<String>,
        prefix: String,
        depth: Int,
        out: MutableList<RemoteFile>
    ) {
        if (depth > 12) throw NextcloudException("Nextcloud folder is nested too deeply to restore.")
        propfind(current, password, segments).forEach { entry ->
            if (!isSafeName(entry.name)) return@forEach
            val childSegments = segments + entry.name
            val relative = if (prefix.isBlank()) entry.name else "$prefix/${entry.name}"
            if (entry.collection) {
                collectRemoteFiles(current, password, childSegments, relative, depth + 1, out)
            } else {
                out += RemoteFile(relative, childSegments)
            }
        }
    }

    private fun isLocalFileCurrent(
        local: File,
        relative: String,
        remoteHashes: Map<String, String>
    ): Boolean {
        if (!local.exists() || local.length() == 0L) return false
        val expected = remoteHashes[relative] ?: return false
        return runCatching { sha256(local).equals(expected, ignoreCase = true) }.getOrDefault(false)
    }

    private fun manifestHashes(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyMap()
        val files = root.getAsJsonArray("files") ?: return emptyMap()
        return buildMap {
            files.forEach { element ->
                val obj = runCatching { element.asJsonObject }.getOrNull() ?: return@forEach
                val path = obj.text("path") ?: return@forEach
                val hash = obj.text("sha256") ?: return@forEach
                if (path.isNotBlank() && hash.isNotBlank()) put(path, hash)
            }
        }
    }

    private fun manifestUpdatedAt(json: String?): Long {
        if (json.isNullOrBlank()) return 0L
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return 0L
        return root.long("updated_at", "updatedAt")
            ?: root.long("generated_at", "generatedAt")
            ?: 0L
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun fetchText(
        current: NextcloudConfig,
        password: String,
        segments: List<String>
    ): String {
        val url = current.davRoot + encodePath(segments.joinToString("/"))
        val request = Request.Builder()
            .url(url)
            .header("Authorization", basicAuth(current.loginName, password))
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        return execute(request, current)
    }

    private fun downloadFile(
        current: NextcloudConfig,
        password: String,
        segments: List<String>,
        target: File
    ) {
        val url = current.davRoot + encodePath(segments.joinToString("/"))
        val request = Request.Builder()
            .url(url)
            .header("Authorization", basicAuth(current.loginName, password))
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        val response = try {
            client.newCall(request).execute()
        } catch (error: IOException) {
            throw NextcloudException(networkMessage(error))
        }
        response.use {
            if (!it.isSuccessful) {
                throw NextcloudException(friendlyError(it.code, it.body?.string().orEmpty()), it.code)
            }
            val body = it.body ?: throw NextcloudException("Nextcloud returned an empty file.")
            body.byteStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }

    private fun buildRecordingFromBundle(
        root: File,
        remoteFolderName: String,
        remotePath: String,
        baseSegments: List<String>
    ): Recording {
        val session = File(root, "session.json")
            .takeIf { it.exists() }
            ?.let { parseSession(it.readText()) }
            ?: DavSession()
        val id = session.id.ifBlank { Ulid.new() }
        val title = session.title.ifBlank { remoteFolderName.ifBlank { "Restored recording" } }

        val audioDir = File(root, "audio")
        val audioFiles = audioDir.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()
        val preferredAudio = session.audio.substringAfterLast('/')
        val audioFile = audioFiles.firstOrNull { it.name == preferredAudio } ?: audioFiles.firstOrNull()

        val photos = parsePhotos(root)
        val chat = parseJsonList<ChatMessage>(File(root, "chats/chat.json"))
            .map { message ->
                if (message.id.isBlank()) message.copy(id = Ulid.new()) else message
            }
        val speakers = File(root, "speakers.json")
            .takeIf { it.exists() }
            ?.let { file ->
                runCatching {
                    gson.fromJson<Map<String, String>>(
                        file.readText(),
                        object : TypeToken<Map<String, String>>() {}.type
                    )
                }.getOrNull()
            }.orEmpty()
        val rawTasks = parseJsonList<TaskItem>(File(root, "tasks/action-items.json"))
            .map { task -> task.copy(recordingId = id, recordingTitle = title) }

        val transcriptVersions = parseTranscriptVersions(root)
        val latestTranscript = File(root, "transcript/latest.json")
            .takeIf { it.exists() }
            ?.let { parseTranscriptVersion(it.readText()) }
        val transcriptVersionList = transcriptVersions.toMutableList()
        if (latestTranscript != null && transcriptVersionList.none { it.version == latestTranscript.version }) {
            transcriptVersionList += latestTranscript
        }
        transcriptVersionList.sortBy { it.version }
        val currentTranscriptVersion = latestTranscript
            ?: transcriptVersionList.firstOrNull { it.version == session.transcriptVersion }
            ?: transcriptVersionList.lastOrNull()
        val transcriptVersion = currentTranscriptVersion?.version ?: maxOf(0, session.transcriptVersion)
        val transcript = currentTranscriptVersion?.segments.orEmpty()
        val transcriptModel = currentTranscriptVersion?.model?.takeIf { it.isNotBlank() }
            ?: session.transcriptModel
        val transcriptProvider = currentTranscriptVersion?.provider?.takeIf { it.isNotBlank() }
            ?: session.transcriptProvider

        val summaryVersions = parseSummaryVersions(root)
        val currentSummaryVersion = summaryVersions.firstOrNull { it.version == session.summaryVersion }
            ?: summaryVersions.maxByOrNull { it.version }
        val tasks = rawTasks
        val summaryList = summaryVersions.map { version ->
            if (version.version == currentSummaryVersion?.version) version.copy(tasks = tasks) else version
        }
        val summary = currentSummaryVersion?.markdown
        val summaryModel = currentSummaryVersion?.let { version ->
            listOf(version.model, version.provider)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
                .takeIf { it.isNotBlank() }
        }
        val summaryProvenance = currentSummaryVersion?.let { version ->
            listOf(
                version.recipeName.ifBlank { recipeById(version.recipeId).name },
                version.model,
                version.provider
            ).filter { it.isNotBlank() }.joinToString(" · ").takeIf { it.isNotBlank() }
        }

        val marks = session.marks.ifEmpty {
            runCatching {
                val timeline = File(root, "timeline.json").takeIf { it.exists() }?.readText()
                if (timeline.isNullOrBlank()) emptyList() else {
                    JsonParser.parseString(timeline).asJsonObject.longArray("marks_ms")
                }
            }.getOrDefault(emptyList())
        }

        return Recording(
            id = id,
            folderName = remoteFolderName,
            title = title,
            createdAt = session.createdAt,
            durationMs = session.durationMs,
            audioFile = audioFile?.let { "recordings/$remoteFolderName/audio/${it.name}" }.orEmpty(),
            recipeId = session.recipeId.ifBlank {
                currentSummaryVersion?.recipeId?.takeIf { it.isNotBlank() } ?: "meeting"
            },
            status = RecordingStatus.READY,
            transcript = transcript,
            speakers = speakers,
            transcriptVersion = transcriptVersion,
            transcriptModel = transcriptModel,
            transcriptProvider = transcriptProvider,
            transcriptVersions = transcriptVersionList,
            summary = summary,
            summaryVersion = currentSummaryVersion?.version ?: maxOf(0, session.summaryVersion),
            summaryModel = summaryModel?.takeIf { it.isNotBlank() },
            summaryProvenance = summaryProvenance?.takeIf { it.isNotBlank() },
            summaryVersions = summaryList,
            gist = summaryGist(summary.orEmpty()),
            tasks = tasks,
            marks = marks,
            photos = photos.ifEmpty {
                if (session.photoCount > 0) {
                    buildPhotosFromFiles(root)
                } else {
                    emptyList()
                }
            },
            chat = chat,
            nextcloudPath = remotePath,
            backedUpAt = System.currentTimeMillis(),
            updatedAt = maxOf(
                session.updatedAt,
                File(root, "manifest.json").takeIf { it.exists() }?.readText()?.let { manifestUpdatedAt(it) } ?: 0L
            ),
            error = null
        )
    }

    private fun parseTranscriptVersions(root: File): List<TranscriptVersion> {
        val dir = File(root, "transcript")
        val versionFiles = dir.listFiles { file ->
            file.isFile && file.name.matches(Regex("v\\d+\\.json"))
        }?.sortedBy { it.name } ?: return emptyList()
        return versionFiles.mapNotNull { file ->
            runCatching { parseTranscriptVersion(file.readText()) }.getOrNull()
        }.sortedBy { it.version }
    }

    private fun parseTranscriptVersion(text: String): TranscriptVersion? {
        val obj = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull() ?: return null
        val segments = parseSegments(obj.get("segments"))
        val version = obj.int("version") ?: 1
        val speakers = segments.mapNotNull { it.speaker }.distinct().size
        return TranscriptVersion(
            version = version,
            model = obj.text("model").orEmpty(),
            provider = obj.text("provider").orEmpty(),
            createdAt = obj.long("created_at", "createdAt") ?: 0L,
            segments = segments,
            speakerCount = obj.int("speaker_count", "speakerCount") ?: speakers
        )
    }

    private fun parseSegments(element: JsonElement?): List<TranscriptSegment> {
        val array = element?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return array.mapNotNull { item ->
            runCatching {
                val obj = item.asJsonObject
                TranscriptSegment(
                    startMs = obj.long("startMs", "start_ms", "start") ?: 0L,
                    endMs = obj.long("endMs", "end_ms", "end") ?: 0L,
                    text = obj.text("text").orEmpty(),
                    speaker = obj.text("speaker")?.takeIf { it.isNotBlank() }
                )
            }.getOrNull()
        }
    }

    private fun parseSummaryVersions(root: File): List<SummaryVersion> {
        val dir = File(root, "ai")
        if (!dir.exists()) return emptyList()
        val versions = mutableMapOf<Int, SummaryVersion>()
        dir.listFiles { file ->
            file.isFile && file.name.matches(Regex("summary_v\\d+\\.json"))
        }?.forEach { file ->
            val version = file.name.removePrefix("summary_v").removeSuffix(".json").toIntOrNull() ?: return@forEach
            val obj = runCatching { JsonParser.parseString(file.readText()).asJsonObject }.getOrNull()
                ?: return@forEach
            versions[version] = SummaryVersion(
                version = version,
                recipeId = obj.text("recipe_id", "recipeId") ?: "meeting",
                recipeName = obj.text("recipe_name", "recipeName").orEmpty(),
                model = obj.text("model") ?: "",
                provider = obj.text("provider").orEmpty(),
                markdown = obj.text("markdown").orEmpty(),
                gist = summaryGist(obj.text("markdown").orEmpty()),
                createdAt = obj.long("created_at", "createdAt") ?: 0L,
                photoIds = obj.stringArray("photo_ids", "photoIds")
            )
        }
        dir.listFiles { file ->
            file.isFile && file.name.matches(Regex("summary_v\\d+\\.md"))
        }?.forEach { file ->
            val version = file.name.removePrefix("summary_v").removeSuffix(".md").toIntOrNull() ?: return@forEach
            if (versions.containsKey(version)) return@forEach
            val markdown = runCatching { file.readText() }.getOrDefault("")
            versions[version] = SummaryVersion(
                version = version,
                markdown = markdown,
                gist = summaryGist(markdown),
                createdAt = file.lastModified()
            )
        }
        return versions.values.sortedBy { it.version }
    }

    private fun parsePhotos(root: File): List<PhotoAttachment> {
        val parsed = parseJsonList<PhotoAttachment>(File(root, "photos.json"))
        return parsed.mapIndexed { index, photo ->
            if (photo.id.isBlank()) photo.copy(id = "restored_photo_$index") else photo
        }
    }

    private fun buildPhotosFromFiles(root: File): List<PhotoAttachment> {
        val dir = File(root, "images")
        return dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name }?.map { file ->
            val match = Regex("photo_(\\d+)_").find(file.name)
            PhotoAttachment(
                id = "restored_${file.name}",
                fileName = file.name,
                offsetMs = match?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L,
                createdAt = file.lastModified()
            )
        }.orEmpty()
    }

    private inline fun <reified T> parseJsonList(file: File): List<T> {
        if (!file.exists()) return emptyList()
        return runCatching {
            gson.fromJson<List<T>>(
                file.readText(),
                object : TypeToken<List<T>>() {}.type
            )
        }.getOrNull().orEmpty()
    }

    private fun summaryGist(markdown: String): String {
        val plain = markdown
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") && it != "---" }
            .joinToString(" ")
            .replace(Regex("[*_`>#-]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (plain.length <= 180) plain else plain.take(177) + "…"
    }

    private fun JsonObject.text(vararg names: String): String? {
        for (name in names) {
            val value = get(name) ?: continue
            if (value.isJsonNull) continue
            if (value.isJsonPrimitive) {
                return runCatching { value.asString }.getOrNull()
            }
        }
        return null
    }

    private fun JsonObject.long(vararg names: String): Long? {
        for (name in names) {
            val value = get(name) ?: continue
            if (value.isJsonNull) continue
            if (value.isJsonPrimitive) {
                return runCatching { value.asLong }.getOrNull()
            }
        }
        return null
    }

    private fun JsonObject.int(vararg names: String): Int? =
        long(*names)?.toInt()

    private fun JsonObject.longArray(vararg names: String): List<Long> {
        for (name in names) {
            val array = get(name)?.takeIf { it.isJsonArray }?.asJsonArray ?: continue
            return array.mapNotNull { item ->
                if (item.isJsonPrimitive) runCatching { item.asLong }.getOrNull() else null
            }
        }
        return emptyList()
    }

    private fun JsonObject.stringArray(vararg names: String): List<String> {
        for (name in names) {
            val array = get(name)?.takeIf { it.isJsonArray }?.asJsonArray ?: continue
            return array.mapNotNull { item ->
                if (item.isJsonPrimitive) runCatching { item.asString }.getOrNull() else null
            }
        }
        return emptyList()
    }

    private fun isSafeName(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." &&
            !name.contains('/') && !name.contains('\\') && !name.contains('\u0000')

    private fun davPath(url: String): String =
        runCatching { URI(url).path }.getOrDefault("").trimEnd('/')

    private fun hrefPath(href: String): String =
        runCatching { URI(href).path }.getOrDefault(href.substringBefore('?')).trimEnd('/')

    private fun decodeDavelName(href: String): String {
        val segment = hrefPath(href).trimEnd('/').substringAfterLast('/')
        return runCatching { URLDecoder.decode(segment, "UTF-8") }.getOrDefault(segment)
    }

    private suspend fun ensureCollections(
        current: NextcloudConfig,
        password: String,
        segments: List<String>,
        alreadyEnsured: MutableSet<String> = mutableSetOf()
    ) {
        var path = ""
        for (segment in segments) {
            path = if (path.isBlank()) segment else "$path/$segment"
            if (!alreadyEnsured.add(path)) continue
            val url = current.davRoot + encodePath(path) + "/"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", basicAuth(current.loginName, password))
                .header("User-Agent", USER_AGENT)
                .method("MKCOL", null)
                .build()
            val response = try {
                client.newCall(request).execute()
            } catch (error: IOException) {
                throw NextcloudException(networkMessage(error))
            }
            response.use {
                val body = it.body?.string().orEmpty()
                if (it.code !in listOf(200, 201, 204, 405)) {
                    throw NextcloudException(friendlyError(it.code, body), it.code)
                }
            }
        }
    }

    private fun putFile(
        current: NextcloudConfig,
        password: String,
        segments: List<String>,
        file: File
    ) {
        val url = current.davRoot + encodePath(segments.joinToString("/"))
        val mime = when (file.extension.lowercase()) {
            "json" -> "application/json"
            "md" -> "text/markdown; charset=utf-8"
            "html" -> "text/html; charset=utf-8"
            "ogg" -> "audio/ogg"
            "m4a" -> "audio/mp4"
            "srt" -> "application/x-subrip"
            "vtt" -> "text/vtt; charset=utf-8"
            "ics" -> "text/calendar; charset=utf-8"
            else -> "application/octet-stream"
        }
        val request = Request.Builder()
            .url(url)
            .header("Authorization", basicAuth(current.loginName, password))
            .header("User-Agent", USER_AGENT)
            .put(file.asRequestBody(mime.toMediaTypeOrNull()))
            .build()
        val response = try {
            client.newCall(request).execute()
        } catch (error: IOException) {
            throw NextcloudException(networkMessage(error))
        }
        response.use {
            val body = it.body?.string().orEmpty()
            if (!it.isSuccessful) {
                throw NextcloudException(friendlyError(it.code, body), it.code)
            }
        }
    }

    private fun execute(request: Request, config: NextcloudConfig? = null): String {
        val response = try {
            client.newCall(request).execute()
        } catch (error: IOException) {
            throw NextcloudException(networkMessage(error))
        }
        response.use {
            val body = it.body?.string().orEmpty()
            if (!it.isSuccessful) {
                throw NextcloudException(friendlyError(it.code, body), it.code)
            }
            return body
        }
    }

    private fun saveConnected(server: String, loginName: String, appPassword: String): NextcloudConfig {
        val cleanServer = normalizeServerUrl(server)
        val current = _config.value
        val next = current.copy(
            serverUrl = cleanServer,
            loginName = loginName.trim(),
            folder = current.folder.ifBlank { "Chronik" },
            connected = true
        )
        secrets.put(SECRET_KEY, appPassword)
        store.write(next)
        _config.value = next
        return next
    }

    private fun requireConnected(): NextcloudConfig {
        val current = _config.value
        if (!current.connected || current.serverUrl.isBlank() || current.loginName.isBlank()) {
            throw NextcloudException("Connect Nextcloud in Settings first.")
        }
        return current
    }

    private fun requirePassword(): String =
        secrets.get(SECRET_KEY)?.takeIf { it.isNotBlank() }
            ?: throw NextcloudException("Nextcloud app password is missing. Reconnect in Settings.")

    private fun basicAuth(loginName: String, password: String): String =
        Credentials.basic(loginName, password, Charsets.UTF_8)

    private fun encodePath(path: String): String =
        path.split('/').filter { it.isNotEmpty() }.joinToString("/") { encodePathSegment(it) }

    private fun networkMessage(error: IOException): String =
        "Could not reach Nextcloud. Check the server URL and connection. (${error.message ?: "network error"})"

    private fun friendlyError(code: Int, body: String): String {
        val detail = try {
            val root = JsonParser.parseString(body).asJsonObject
            val message = root.get("message") ?: root.get("error")
            when {
                message == null -> ""
                message.isJsonPrimitive -> message.asString
                message.isJsonObject -> message.asJsonObject.get("message")?.asString ?: ""
                else -> ""
            }
        } catch (_: Exception) {
            ""
        }
        return when (code) {
            401, 403 -> "Nextcloud rejected the login. Reconnect or create a new app password."
            404 -> "That Nextcloud path was not found. Check the server URL."
            409 -> "A parent folder is missing on Nextcloud."
            507 -> "Nextcloud storage is full."
            in 500..599 -> "Nextcloud is temporarily unavailable (HTTP $code)."
            else -> "Nextcloud request failed (HTTP $code).${if (detail.isBlank()) "" else " $detail"}"
        }
    }

    companion object {
        private const val DAYBOOK_FILE = "daybook.json"
        private const val SYNC_TOLERANCE_MS = 2_000L
        private const val SECRET_KEY = "nextcloud.password"
        private const val USER_AGENT = "Chronik/2.0 (Android)"
        private val XML_MEDIA = "application/xml; charset=utf-8".toMediaType()
        private const val PROPFIND_BODY =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<d:propfind xmlns:d=\"DAV:\"><d:prop>" +
                "<d:resourcetype/><d:getcontentlength/><d:getlastmodified/>" +
                "</d:prop></d:propfind>"

        fun normalizeServerUrl(raw: String): String {
            var value = raw.trim()
            if (value.isBlank()) return ""
            if (!value.startsWith("http://") && !value.startsWith("https://")) {
                value = "https://$value"
            }
            value = value.trimEnd('/')
            val remoteIndex = value.indexOf("/remote.php")
            if (remoteIndex > 0) value = value.substring(0, remoteIndex)
            val indexIndex = value.indexOf("/index.php")
            if (indexIndex > 0) value = value.substring(0, indexIndex)
            return value.trimEnd('/')
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.MINUTES)
            .build()
    }
}
