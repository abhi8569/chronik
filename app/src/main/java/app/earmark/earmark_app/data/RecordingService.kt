package app.earmark.earmark_app.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.earmark.earmark_app.EarmarkApp
import app.earmark.earmark_app.MainActivity
import app.earmark.earmark_app.R
import app.earmark.earmark_app.util.TimeFormat
import app.earmark.earmark_app.util.Ulid
import app.earmark.earmark_app.util.slugify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.log10

class RecordingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: Session? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var ticker: Job? = null
    private lateinit var controller: RecordingController
    private lateinit var library: LibraryRepository
    private lateinit var preferences: PreferencesRepository
    private val notificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onCreate() {
        super.onCreate()
        val container = (application as EarmarkApp).container
        controller = container.recordingController
        library = container.library
        preferences = container.preferences
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (session == null) {
                    startInForeground(buildNotification(0, false))
                    beginSession()
                }
            }

            ACTION_TOGGLE_PAUSE -> togglePause()
            ACTION_EARMARK -> addEarmark()
            ACTION_STOP -> finishSession()
            else -> if (session == null) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startInForeground(notification: Notification) {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
        )
    }

    private fun beginSession() {
        val startedAt = System.currentTimeMillis()
        val title = TimeFormat.defaultRecordingTitle(startedAt)
        val folderName = "${TimeFormat.folderStamp(startedAt)}_${slugify(title)}_${Ulid.new()}"
        val audioDir = File(library.recordingDir(folderName), "audio").apply { mkdirs() }

        scope.launch {
            // MediaRecorder.prepare() touches audio hardware and can take noticeable time on
            // some devices. Keep it off the main thread so the foreground notification and
            // service callbacks stay responsive.
            val prepared = withContext(Dispatchers.IO) {
                val quality = preferences.recordingQuality.value
                runCatching { prepareRecorder(audioDir, quality, useOgg = false) }
                    .recoverCatching { prepareRecorder(audioDir, quality, useOgg = true) }
                    .getOrNull()
            }
            if (prepared == null) {
                audioDir.deleteRecursively()
                controller.onFailure(
                    "Could not start the microphone. Check RECORD_AUDIO permission and try again."
                )
                stopForegroundSafely()
                stopSelf()
                return@launch
            }

            val startError = withContext(Dispatchers.IO) {
                runCatching { prepared.first.start() }.exceptionOrNull()
            }
            if (startError != null) {
                runCatching { prepared.first.release() }
                prepared.second.delete()
                library.recordingDir(folderName).deleteRecursively()
                controller.onFailure("Could not start recording. ${startError.message ?: ""}".trim())
                stopForegroundSafely()
                stopSelf()
                return@launch
            }

            acquireWakeLock()
            session = Session(
                id = Ulid.new(),
                folderName = folderName,
                title = title,
                startedAt = startedAt,
                recorder = prepared.first,
                audioFile = prepared.second,
                resumeAt = System.currentTimeMillis()
            )
            startTicker()
        }
    }

    private fun prepareRecorder(audioDir: File, quality: String, useOgg: Boolean): Pair<MediaRecorder, File> {
        val extension = if (useOgg) "ogg" else "m4a"
        val file = File(audioDir, "recording.$extension")
        if (file.exists()) file.delete()
        val (sampleRate, bitRate) = when (quality) {
            "low" -> 24000 to 32000
            "high" -> 48000 to 96000
            else -> 44100 to 64000
        }
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            if (useOgg) {
                recorder.setOutputFormat(MediaRecorder.OutputFormat.OGG)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
                recorder.setAudioSamplingRate(48000)
                recorder.setAudioChannels(1)
                recorder.setAudioEncodingBitRate(32000)
            } else {
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioSamplingRate(sampleRate)
                recorder.setAudioChannels(1)
                recorder.setAudioEncodingBitRate(bitRate)
            }
            recorder.setOutputFile(file.absolutePath)
            recorder.prepare()
            return recorder to file
        } catch (error: Exception) {
            runCatching { recorder.release() }
            file.delete()
            throw error
        }
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                val current = session ?: break
                emitState(current)
                delay(50)
            }
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "earmark:recording").apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    private fun emitState(current: Session) {
        val elapsed = elapsedMs(current)
        val amplitude = if (current.paused) 0f else readAmplitude(current)
        if (!current.paused) {
            current.amplitudes += amplitude
            while (current.amplitudes.size > 64) current.amplitudes.removeAt(0)
        }
        controller.onUpdate(
            RecordingUiState.Active(
                id = current.id,
                folderName = current.folderName,
                title = current.title,
                startedAt = current.startedAt,
                elapsedMs = elapsed,
                paused = current.paused,
                amplitude = amplitude,
                amplitudes = current.amplitudes.toList(),
                earmarks = current.earmarks.toList(),
                photoCount = controller.pendingPhotos().size
            )
        )
        val second = (elapsed / 1000).toInt()
        if (second != current.lastNotificationSecond) {
            current.lastNotificationSecond = second
            notificationManager.notify(
                NOTIFICATION_ID,
                buildNotification(elapsed, current.paused)
            )
        }
    }

    private fun readAmplitude(current: Session): Float {
        return try {
            val raw = current.recorder.maxAmplitude.coerceIn(0, 32767)
            // Perceptual level: map roughly -50 dB..0 dB to 0..1 instead of using raw linear peak.
            val db = 20f * log10((raw.coerceAtLeast(1) / 32767f))
            val normalized = ((db + 50f) / 50f).coerceIn(0f, 1f)
            // Fast attack, slower release so the bars feel responsive without jittering.
            val previous = current.smoothedLevel
            val next = if (normalized > previous) {
                previous + (normalized - previous) * 0.65f
            } else {
                previous + (normalized - previous) * 0.22f
            }
            current.smoothedLevel = next
            next
        } catch (_: Exception) {
            0f
        }
    }

    private fun togglePause() {
        val current = session ?: return
        val now = System.currentTimeMillis()
        if (current.paused) {
            try {
                current.recorder.resume()
            } catch (_: Exception) {
                return
            }
            current.paused = false
            current.resumeAt = now
        } else {
            try {
                current.recorder.pause()
            } catch (_: Exception) {
                return
            }
            current.accumulatedMs += (now - current.resumeAt).coerceAtLeast(0)
            current.paused = true
            current.smoothedLevel = 0f
        }
        emitState(current)
        notificationManager.notify(
            NOTIFICATION_ID,
            buildNotification(elapsedMs(current), current.paused)
        )
    }

    private fun addEarmark() {
        val current = session ?: return
        current.earmarks += elapsedMs(current)
        emitState(current)
    }

    private fun finishSession() {
        val current = session ?: run {
            stopSelf()
            return
        }
        session = null
        ticker?.cancel()
        ticker = null
        val now = System.currentTimeMillis()
        if (!current.paused) {
            current.accumulatedMs += (now - current.resumeAt).coerceAtLeast(0)
        }
        val durationMs = current.accumulatedMs.coerceAtLeast(0)
        controller.onFinishing(current.title)

        var stopError: Exception? = null
        try {
            current.recorder.stop()
        } catch (error: Exception) {
            stopError = error
        } finally {
            runCatching { current.recorder.reset() }
            runCatching { current.recorder.release() }
        }

        if (stopError != null || durationMs < 700L || current.audioFile.length() < 256L) {
            current.audioFile.delete()
            library.recordingDir(current.folderName).deleteRecursively()
            controller.clearPhotos()
            controller.onFailure("Recording was too short to save. Try a few more seconds.")
            stopForegroundSafely()
            stopSelf()
            return
        }

        val recording = Recording(
            id = current.id,
            folderName = current.folderName,
            title = current.title,
            createdAt = current.startedAt,
            durationMs = durationMs,
            audioFile = "recordings/${current.folderName}/audio/${current.audioFile.name}",
            recipeId = preferences.lastRecipeId,
            status = RecordingStatus.READY,
            earmarks = current.earmarks.toList(),
            photos = controller.pendingPhotos()
        )
        scope.launch {
            withContext(Dispatchers.IO) { library.add(recording) }
            if (preferences.autoTranscribe.value) {
                preferences.queueAutoTranscribe(recording.id)
            }
            controller.clearPhotos()
            controller.onSaved(recording.id)
            stopForegroundSafely()
            stopSelf()
        }
    }

    private fun elapsedMs(current: Session): Long {
        return if (current.paused) {
            current.accumulatedMs
        } else {
            current.accumulatedMs + (System.currentTimeMillis() - current.resumeAt).coerceAtLeast(0)
        }
    }

    private fun buildNotification(elapsedMs: Long, paused: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pauseIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, RecordingService::class.java).setAction(ACTION_TOGGLE_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val earmarkIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, RecordingService::class.java).setAction(ACTION_EARMARK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, RecordingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_earmark)
            .setContentTitle(
                if (paused) "Recording paused · ${TimeFormat.duration(elapsedMs)}"
                else "Recording · ${TimeFormat.duration(elapsedMs)}"
            )
            .setContentText(if (paused) "Tap resume when you are ready" else "Earmark is listening")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                if (paused) "Resume" else "Pause",
                pauseIntent
            )
            .addAction(android.R.drawable.ic_input_add, "Earmark", earmarkIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Recording",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Live recording controls and timer"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun stopForegroundSafely() {
        releaseWakeLock()
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    override fun onDestroy() {
        ticker?.cancel()
        releaseWakeLock()
        session?.let { current ->
            runCatching { current.recorder.stop() }
            runCatching { current.recorder.release() }
        }
        session = null
        scope.cancel()
        super.onDestroy()
    }

    private data class Session(
        val id: String,
        val folderName: String,
        val title: String,
        val startedAt: Long,
        val recorder: MediaRecorder,
        val audioFile: File,
        var accumulatedMs: Long = 0L,
        var resumeAt: Long,
        var paused: Boolean = false,
        val amplitudes: MutableList<Float> = mutableListOf(),
        val earmarks: MutableList<Long> = mutableListOf(),
        var lastNotificationSecond: Int = -1,
        var smoothedLevel: Float = 0f
    )

    companion object {
        const val ACTION_START = "app.earmark.action.START_RECORDING"
        const val ACTION_TOGGLE_PAUSE = "app.earmark.action.TOGGLE_PAUSE"
        const val ACTION_EARMARK = "app.earmark.action.EARMARK"
        const val ACTION_STOP = "app.earmark.action.STOP_RECORDING"
        private const val CHANNEL_ID = "earmark_recording"
        private const val NOTIFICATION_ID = 4101
    }
}
