package app.chronik.chronik_app.data

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * Splits an M4A/AAC recording into smaller parts without re-encoding.
 * Long recordings exceed upstream speech-to-text processing timeouts (and sometimes MB caps),
 * so Chronik transcribes parts and stitches the timestamped segments back together.
 */
class AudioSplitter(private val context: Context) {

    data class Chunk(
        val file: File,
        val offsetMs: Long,
        val durationMs: Long
    )

    suspend fun split(input: File, durationMs: Long, chunkMs: Long): List<Chunk> = withContext(Dispatchers.IO) {
        require(input.exists() && input.length() > 32L) { "Audio file is missing or empty." }
        require(durationMs > 0L) { "Recording duration is unknown." }
        val totalMs = if (durationMs > 0) durationMs else readDurationMs(input)
        val dir = File(context.cacheDir, "transcribe_parts/${System.nanoTime()}").apply { mkdirs() }
        val count = ((totalMs + chunkMs - 1) / chunkMs).toInt().coerceAtLeast(1)
        val chunks = mutableListOf<Chunk>()
        try {
            for (index in 0 until count) {
                val startMs = index * chunkMs
                val endMs = min(totalMs, startMs + chunkMs)
                val out = File(dir, "part_%03d.m4a".format(index))
                extractChunk(input, out, startMs, endMs)
                if (!out.exists() || out.length() < 32L) {
                    throw IllegalStateException("Could not split this recording for transcription.")
                }
                chunks += Chunk(out, startMs, endMs - startMs)
            }
            chunks
        } catch (error: Exception) {
            dir.deleteRecursively()
            throw error
        }
    }

    fun cleanup(chunks: List<Chunk>) {
        chunks.firstOrNull()?.file?.parentFile?.deleteRecursively()
    }

    private fun readDurationMs(input: File): Long {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(input.absolutePath)
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        format.getLong(MediaFormat.KEY_DURATION)
                    } else 0L
                    if (durationUs > 0L) return durationUs / 1000L
                }
            }
        } finally {
            extractor.release()
        }
        return 0L
    }

    private fun extractChunk(input: File, output: File, startMs: Long, endMs: Long) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(input.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (index in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(index)
                val mime = candidate.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = index
                    format = candidate
                    break
                }
            }
            if (trackIndex < 0 || format == null) {
                throw IllegalStateException("No audio track found in the recording.")
            }
            extractor.selectTrack(trackIndex)
            val startUs = startMs * 1000L
            val endUs = endMs * 1000L
            if (startUs > 0L) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxTrack = muxer.addTrack(format)
            muxer.start()
            val maxInput = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
            } else 0
            val buffer = ByteBuffer.allocate(max(1 shl 20, maxInput))
            val info = MediaCodec.BufferInfo()
            var baseUs = -1L
            var written = 0
            while (true) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val timeUs = extractor.sampleTime
                if (timeUs >= endUs) break
                if (timeUs < startUs) {
                    extractor.advance()
                    continue
                }
                if (baseUs < 0L) baseUs = timeUs
                buffer.position(0)
                buffer.limit(size)
                info.set(0, size, timeUs - baseUs, extractor.sampleFlags)
                muxer.writeSampleData(muxTrack, buffer, info)
                written++
                extractor.advance()
            }
            if (written == 0) throw IllegalStateException("A transcription chunk was empty.")
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }
}
