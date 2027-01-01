package app.chronik.chronik_app.data

import android.content.Context
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

class GoogleDriveException(message: String, val statusCode: Int? = null) : Exception(message)

data class GoogleDriveConfig(
    val connected: Boolean = false,
    val email: String = "",
    val folderId: String = ""
)

data class GoogleDriveRestoreResult(
    val restoredRecordings: Int = 0,
    val skippedRecordings: Int = 0,
    val replacedLocalFiles: Int = 0,
    val daybookRestored: DaybookRestoreResult? = null,
    val warnings: List<String> = emptyList(),
    val failures: List<String> = emptyList()
)

private data class DriveFile(
    val id: String,
    val name: String,
    val size: Long,
    val modifiedTime: String,
    val appProperties: Map<String, String>
)

/**
 * Google Drive backup backend. Uses the phone's Google account picker via
 * Google Sign-In and the drive.file scope, so Chronik only sees files it creates
 * in the visible Chronik folder. No OAuth client secret or refresh token is stored.
 */
class GoogleDriveRepository(
    private val context: Context,
    private val exporter: BundleExporter,
    private val library: LibraryRepository,
    private val daybook: DaybookRepository,
    private val nextcloud: NextcloudRepository,
    private val client: OkHttpClient = defaultClient()
) {
    private val gson = Gson()
    private val store = JsonFileStore<GoogleDriveConfig>(
        context,
        "google_drive.json",
        GoogleDriveConfig::class.java,
        { GoogleDriveConfig() }
    )
    private val _config = MutableStateFlow(store.read())
    val config: StateFlow<GoogleDriveConfig> = _config.asStateFlow()

    fun signInClient(): GoogleSignInClient {
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(DRIVE_SCOPE))
            .requestServerAuthCode(WEB_CLIENT_ID)
            .build()
        return GoogleSignIn.getClient(context, options)
    }

    fun currentAccount(): GoogleSignInAccount? = GoogleSignIn.getLastSignedInAccount(context)

    suspend fun connect(account: GoogleSignInAccount) {
        val next = _config.value.copy(
            connected = true,
            email = account.email.orEmpty()
        )
        store.write(next)
        _config.value = next
    }

    suspend fun disconnect() {
        store.write(GoogleDriveConfig())
        _config.value = GoogleDriveConfig()
        runCatching { signInClient().signOut() }
    }

    suspend fun backupAll(
        recordings: List<Recording>,
        onProgress: (done: Int, total: Int, title: String) -> Unit
    ): BackupAllResult = withContext(Dispatchers.IO) {
        requireConnected()
        val token = accessToken()
        val folderId = ensureFolder(token)
        val remoteFiles = listFiles(token, folderId)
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

        val remoteBundles = remoteFiles
            .filter { it.appProperties["chronikKind"] == "recording-bundle" }
            .associateBy { it.appProperties["chronikFolder"].orEmpty() }

        recordings.forEachIndexed { index, recording ->
            onProgress(index, total, recording.title)
            var zip: File? = null
            try {
                val existing = remoteBundles[recording.folderName]
                val remoteUpdatedAt = existing?.appProperties?.get("chronikUpdatedAt")?.toLongOrNull() ?: 0L
                if (existing != null && remoteUpdatedAt > recording.updatedAt + SYNC_TOLERANCE_MS) {
                    recordingsSkippedRemoteNewer++
                    warnings += "${recording.title}: Google Drive has a newer version. Nothing was uploaded."
                    return@forEachIndexed
                }
                zip = exporter.exportZip(recording)
                val sha = sha256(zip)
                if (existing != null && existing.appProperties["chronikSha256"] == sha) {
                    recordingsUpToDate++
                    return@forEachIndexed
                }
                val name = "${recording.folderName}.chronik.zip"
                val props = mapOf(
                    "chronikKind" to "recording-bundle",
                    "chronikFolder" to recording.folderName,
                    "chronikTitle" to recording.title.take(100),
                    "chronikUpdatedAt" to recording.updatedAt.toString(),
                    "chronikSha256" to sha
                )
                uploadFile(
                    token = token,
                    folderId = folderId,
                    existingId = existing?.id,
                    name = name,
                    file = zip,
                    mimeType = "application/zip",
                    appProperties = props
                )
                recordingsUploaded++
                filesUploaded++
                if (existing != null) {
                    warnings += "${recording.title}: Replaced the existing Google Drive bundle with this device's newer version."
                }
            } catch (error: Exception) {
                failures += "${recording.title}: ${error.message ?: "Google Drive backup failed"}"
            } finally {
                zip?.delete()
            }
        }

        if (includesDaybook) {
            onProgress(recordings.size, total, "Daybook recaps")
            try {
                val remoteDaybook = remoteFiles.firstOrNull { it.appProperties["chronikKind"] == "daybook" }
                val remoteJson = remoteDaybook?.let { downloadText(token, it.id) }
                var mergedRemote = 0
                if (remoteJson != null) {
                    mergedRemote = try {
                        daybook.restoreBackupJson(remoteJson).total
                    } catch (error: IllegalArgumentException) {
                        daybookSkipped = true
                        warnings += "Daybook: The remote backup could not be read; it was left untouched."
                        return@withContext buildResult(
                            failures, warnings, filesUploaded, recordingsUploaded,
                            recordingsUpToDate, recordingsSkippedRemoteNewer,
                            daybookUploaded, daybookUpToDate, daybookSkipped
                        )
                    }
                }
                val (json, changed) = daybook.backupJsonIfChanged(remoteJson)
                if (mergedRemote > 0) {
                    warnings += "Daybook: Merged $mergedRemote newer remote item${if (mergedRemote == 1) "" else "s"} into this device before uploading."
                }
                if (!changed) {
                    daybookUpToDate = true
                } else {
                    val staging = File(context.cacheDir, "drive-daybook.json")
                    try {
                        staging.writeText(json)
                        uploadFile(
                            token = token,
                            folderId = folderId,
                            existingId = remoteDaybook?.id,
                            name = "daybook.json",
                            file = staging,
                            mimeType = "application/json",
                            appProperties = mapOf("chronikKind" to "daybook")
                        )
                        daybookUploaded = true
                        filesUploaded++
                        if (remoteDaybook != null) {
                            warnings += "Daybook: The remote file was replaced with the merged copy."
                        }
                    } finally {
                        staging.delete()
                    }
                }
            } catch (error: Exception) {
                failures += "Daybook recaps: ${error.message ?: "Google Drive backup failed"}"
            }
        }
        onProgress(total, total, "Done")
        buildResult(
            failures, warnings, filesUploaded, recordingsUploaded,
            recordingsUpToDate, recordingsSkippedRemoteNewer,
            daybookUploaded, daybookUpToDate, daybookSkipped
        )
    }

    private fun buildResult(
        failures: List<String>,
        warnings: List<String>,
        filesUploaded: Int,
        recordingsUploaded: Int,
        recordingsUpToDate: Int,
        recordingsSkippedRemoteNewer: Int,
        daybookUploaded: Boolean,
        daybookUpToDate: Boolean,
        daybookSkipped: Boolean
    ) = BackupAllResult(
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

    suspend fun restoreAll(
        onProgress: (done: Int, total: Int, title: String) -> Unit
    ): GoogleDriveRestoreResult = withContext(Dispatchers.IO) {
        requireConnected()
        val token = accessToken()
        val folderId = ensureFolder(token)
        val remoteFiles = listFiles(token, folderId)
        val bundles = remoteFiles.filter { it.appProperties["chronikKind"] == "recording-bundle" }
        val daybookFile = remoteFiles.firstOrNull { it.appProperties["chronikKind"] == "daybook" }
        val failures = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        var restored = 0
        var skipped = 0
        var replacedLocalFiles = 0
        val total = bundles.size + if (daybookFile != null) 1 else 0
        var step = 0

        for (bundle in bundles) {
            val folderName = bundle.appProperties["chronikFolder"].orEmpty()
            val title = bundle.appProperties["chronikTitle"].orEmpty().ifBlank { folderName }
            onProgress(step++, total, title)
            try {
                if (folderName.isBlank()) continue
                val remoteUpdatedAt = bundle.appProperties["chronikUpdatedAt"]?.toLongOrNull() ?: 0L
                val existing = library.recordings.value.firstOrNull { it.folderName == folderName }
                if (existing != null && (remoteUpdatedAt == 0L || existing.updatedAt >= remoteUpdatedAt - SYNC_TOLERANCE_MS)) {
                    skipped++
                    warnings += "$title: Skipped restore because this device's copy is newer or has no older revision."
                    continue
                }
                val localFolder = existing?.folderName ?: uniqueFolderName(folderName)
                val target = library.recordingDir(localFolder)
                val staging = File(context.cacheDir, "drive-restore-${System.nanoTime()}")
                val zip = File(context.cacheDir, "drive-restore-${System.nanoTime()}.zip")
                try {
                    downloadFile(token, bundle.id, zip)
                    extractZip(zip, staging)
                    val replaced = if (existing != null) {
                        countReplacedFiles(staging, target)
                    } else 0
                    staging.copyRecursively(target, overwrite = true)
                    nextcloud.importLocalBundle(
                        root = target,
                        folderName = localFolder,
                        remoteLabel = "Google Drive/${bundle.name}",
                        preferredId = existing?.id
                    )
                    restored++
                    replacedLocalFiles += replaced
                    if (replaced > 0) {
                        warnings += "$title: Replaced $replaced existing local file${if (replaced == 1) "" else "s"} with the Google Drive version."
                    }
                } finally {
                    staging.deleteRecursively()
                    zip.delete()
                }
            } catch (error: Exception) {
                failures += "$title: ${error.message ?: "Google Drive restore failed"}"
            }
        }

        var daybookResult: DaybookRestoreResult? = null
        if (daybookFile != null) {
            onProgress(step, total, "Daybook recaps")
            try {
                val json = downloadText(token, daybookFile.id)
                daybookResult = daybook.restoreBackupJson(json)
            } catch (error: Exception) {
                failures += "Daybook recaps: ${error.message ?: "Google Drive restore failed"}"
            }
        }
        onProgress(total, total, "Done")
        GoogleDriveRestoreResult(
            restoredRecordings = restored,
            skippedRecordings = skipped,
            replacedLocalFiles = replacedLocalFiles,
            daybookRestored = daybookResult,
            warnings = warnings,
            failures = failures
        )
    }

    private fun uniqueFolderName(base: String): String {
        var proposed = base.ifBlank { "restored" }
        var suffix = 2
        while (library.recordingDir(proposed).exists()) {
            proposed = "${base}_restored${suffix++}"
        }
        return proposed
    }

    private fun countReplacedFiles(source: File, target: File): Int =
        source.walkTopDown().filter { it.isFile }.count { file ->
            val relative = file.relativeTo(source).path
            val local = File(target, relative)
            local.exists() && sha256(local) != sha256(file)
        }

    private fun extractZip(zip: File, destination: File) {
        destination.mkdirs()
        val rootPath = destination.canonicalFile.toPath()
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                if (entry.isDirectory) continue
                val target = File(destination, entry.name).canonicalFile
                if (!target.toPath().startsWith(rootPath)) {
                    throw GoogleDriveException("The Google Drive bundle contained an unsafe path.")
                }
                target.parentFile?.mkdirs()
                target.outputStream().use { output -> input.copyTo(output) }
                input.closeEntry()
            }
        }
    }

    private suspend fun accessToken(): String = withContext(Dispatchers.IO) {
        val account = currentAccount()?.account
            ?: throw GoogleDriveException("Connect Google Drive in Settings first.")
        try {
            GoogleAuthUtil.getToken(context, account, "oauth2:$DRIVE_SCOPE")
                ?.takeIf { it.isNotBlank() }
                ?: throw GoogleDriveException("Google Drive did not return an access token. Connect again.")
        } catch (error: UserRecoverableAuthException) {
            throw GoogleDriveException("Google Drive permission expired. Tap Connect Google Drive again.")
        } catch (error: IOException) {
            throw GoogleDriveException("Google Drive authentication failed. Check your connection.")
        }
    }

    private fun requireConnected() {
        if (!_config.value.connected) throw GoogleDriveException("Connect Google Drive in Settings first.")
    }

    private fun ensureFolder(token: String): String {
        val cached = _config.value.folderId
        if (cached.isNotBlank()) return cached
        val query = "name = 'Chronik' and mimeType = 'application/vnd.google-apps.folder' and trashed = false and 'root' in parents"
        val url = FILES_URL.toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("spaces", "drive")
            .addQueryParameter("fields", "files(id,name)")
            .addQueryParameter("pageSize", "10")
            .build()
        val existing = getJson(url, token).getAsJsonArray("files")
            ?.firstOrNull()?.asJsonObject?.get("id")?.asString
        val folderId = if (!existing.isNullOrBlank()) {
            existing
        } else {
            val metadata = JsonObject().apply {
                addProperty("name", "Chronik")
                addProperty("mimeType", "application/vnd.google-apps.folder")
            }
            val created = postJson(FILES_URL.toHttpUrl(), token, metadata.toString())
            created.get("id")?.asString ?: throw GoogleDriveException("Could not create the Chronik folder in Google Drive.")
        }
        val next = _config.value.copy(folderId = folderId)
        store.write(next)
        _config.value = next
        return folderId
    }

    private fun listFiles(token: String, folderId: String): List<DriveFile> {
        val out = mutableListOf<DriveFile>()
        var pageToken: String? = null
        do {
            val builder = FILES_URL.toHttpUrl().newBuilder()
                .addQueryParameter("q", "'$folderId' in parents and trashed = false")
                .addQueryParameter("spaces", "drive")
                .addQueryParameter("pageSize", "1000")
                .addQueryParameter("fields", "nextPageToken,files(id,name,size,modifiedTime,appProperties)")
            if (!pageToken.isNullOrBlank()) builder.addQueryParameter("pageToken", pageToken)
            val obj = getJson(builder.build(), token)
            obj.getAsJsonArray("files")?.forEach { element ->
                val file = element.asJsonObject
                val props = file.getAsJsonObject("appProperties")?.entrySet()?.associate {
                    it.key to it.value.asString
                }.orEmpty()
                out += DriveFile(
                    id = file.get("id")?.asString.orEmpty(),
                    name = file.get("name")?.asString.orEmpty(),
                    size = file.get("size")?.asLong ?: 0L,
                    modifiedTime = file.get("modifiedTime")?.asString.orEmpty(),
                    appProperties = props
                )
            }
            pageToken = obj.get("nextPageToken")?.asString
        } while (!pageToken.isNullOrBlank())
        return out
    }

    private fun uploadFile(
        token: String,
        folderId: String,
        existingId: String?,
        name: String,
        file: File,
        mimeType: String,
        appProperties: Map<String, String>
    ) {
        val metadata = JsonObject().apply {
            addProperty("name", name)
            if (existingId == null) {
                add("parents", gson.toJsonTree(listOf(folderId)))
            }
            add("appProperties", gson.toJsonTree(appProperties))
        }
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("metadata", null, metadata.toString().toRequestBody(JSON_MEDIA))
            .addFormDataPart("file", name, file.asRequestBody(mimeType.toMediaType()))
            .build()
        val url = if (existingId == null) {
            UPLOAD_URL.toHttpUrl().newBuilder()
                .addQueryParameter("uploadType", "multipart")
                .addQueryParameter("fields", "id,name,size,modifiedTime,appProperties")
                .build()
        } else {
            "$UPLOAD_URL/$existingId".toHttpUrl().newBuilder()
                .addQueryParameter("uploadType", "multipart")
                .addQueryParameter("fields", "id,name,size,modifiedTime,appProperties")
                .build()
        }
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .method(if (existingId == null) "POST" else "PATCH", multipart)
            .build()
        executeJson(request)
    }

    private fun postJson(url: HttpUrl, token: String, json: String): JsonObject {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .post(json.toRequestBody(JSON_MEDIA))
            .build()
        return executeJson(request)
    }

    private fun getJson(url: HttpUrl, token: String): JsonObject {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        return executeJson(request)
    }

    private fun executeJson(request: Request): JsonObject {
        val response = try {
            client.newCall(request).execute()
        } catch (error: IOException) {
            throw GoogleDriveException("Could not reach Google Drive. Check your connection.")
        }
        response.use {
            val body = it.body?.string().orEmpty()
            if (!it.isSuccessful) {
                val message = runCatching {
                    JsonParser.parseString(body).asJsonObject
                        .getAsJsonObject("error")
                        ?.get("message")?.asString
                }.getOrNull()
                throw GoogleDriveException(message ?: "Google Drive request failed (${it.code}).", it.code)
            }
            return runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull() ?: JsonObject()
        }
    }

    private fun downloadFile(token: String, fileId: String, target: File) {
        val url = "$FILES_URL/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        val response = try {
            client.newCall(request).execute()
        } catch (error: IOException) {
            throw GoogleDriveException("Could not download from Google Drive. Check your connection.")
        }
        response.use {
            if (!it.isSuccessful) {
                throw GoogleDriveException("Google Drive download failed (${it.code}).", it.code)
            }
            val body = it.body ?: throw GoogleDriveException("Google Drive returned an empty file.")
            body.byteStream().use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        }
    }

    private fun downloadText(token: String, fileId: String): String {
        val temp = File(context.cacheDir, "drive-download-${System.nanoTime()}")
        try {
            downloadFile(token, fileId, temp)
            return temp.readText()
        } finally {
            temp.delete()
        }
    }

    companion object {
        private const val WEB_CLIENT_ID =
            "73144021847-b4s3ivuepdetqm5rfnnk0qr1t4qnbj8g.apps.googleusercontent.com"
        private const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        private const val FILES_URL = "https://www.googleapis.com/drive/v3/files"
        private const val UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files"
        private const val SYNC_TOLERANCE_MS = 2_000L
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.MINUTES)
            .readTimeout(10, TimeUnit.MINUTES)
            .callTimeout(20, TimeUnit.MINUTES)
            .build()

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
            return digest.digest().joinToString("") { String.format(Locale.US, "%02x", it) }
        }
    }
}
