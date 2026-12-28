package app.earmark.earmark_app.data

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Converts legacy Ogg/Opus recordings into AAC-in-MP4 (m4a) for speech-to-text.
 * M4A/AAC and MP3/WAV are the formats accepted by the widest range of STT APIs;
 * keeping the original Ogg file untouched means playback and exports are unchanged.
 */
class AudioConverter(private val context: Context) {
    suspend fun toM4a(input: File): File = withContext(Dispatchers.Main.immediate) {
        val output = File(input.parentFile, "${input.nameWithoutExtension}_stt.m4a")
        if (output.exists() && output.length() > 1024L && output.lastModified() >= input.lastModified()) {
            return@withContext output
        }
        output.delete()
        suspendCancellableCoroutine { continuation ->
            lateinit var transformer: Transformer
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (!continuation.isActive) return
                    if (output.exists() && output.length() > 1024L) {
                        continuation.resume(output)
                    } else {
                        output.delete()
                        continuation.resumeWithException(
                            IllegalStateException("Audio conversion produced an empty file.")
                        )
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    output.delete()
                    if (continuation.isActive) {
                        continuation.resumeWithException(exportException)
                    }
                }
            }
            transformer = Transformer.Builder(context)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(listener)
                .build()
            continuation.invokeOnCancellation {
                runCatching { transformer.cancel() }
                output.delete()
            }
            val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(input))).build()
            try {
                transformer.start(item, output.absolutePath)
            } catch (error: Exception) {
                output.delete()
                if (continuation.isActive) {
                    continuation.resumeWithException(error)
                }
            }
        }
    }
}
