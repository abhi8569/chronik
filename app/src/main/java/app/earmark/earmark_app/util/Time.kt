package app.earmark.earmark_app.util

import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

object TimeFormat {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy · HH:mm")
    private val dayFormatter = DateTimeFormatter.ofPattern("EEEE, MMM d")

    fun clock(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(timeFormatter)

    fun dateTime(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(dateTimeFormatter)

    fun dayLabel(epochMs: Long, now: Long = System.currentTimeMillis()): String {
        val zone = ZoneId.systemDefault()
        val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (date) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> date.format(dayFormatter)
        }
    }

    fun dateKey(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    fun dateLabel(date: LocalDate, now: LocalDate = LocalDate.now()): String = when (date) {
        now -> "Today"
        now.minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern("EEEE, MMM d"))
    }

    fun monthTitle(month: java.time.YearMonth): String =
        month.format(DateTimeFormatter.ofPattern("MMMM yyyy"))

    fun weekLabel(date: LocalDate): String {
        val start = date.minusDays((date.dayOfWeek.value - 1).toLong())
        val end = start.plusDays(6)
        val fmt = DateTimeFormatter.ofPattern("MMM d")
        return "${start.format(fmt)} – ${end.format(fmt)}"
    }

    fun weekKey(date: LocalDate): String {
        val start = date.minusDays((date.dayOfWeek.value - 1).toLong())
        return start.toString()
    }

    fun defaultRecordingTitle(epochMs: Long): String {
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        return "Recording - " + Instant.ofEpochMilli(epochMs)
            .atZone(ZoneId.systemDefault())
            .format(formatter)
    }

    fun folderStamp(epochMs: Long): String {
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm")
        return Instant.ofEpochMilli(epochMs)
            .atZone(ZoneId.systemDefault())
            .format(formatter)
    }

    fun duration(ms: Long): String {
        val totalSeconds = max(0, ms / 1000)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun timestamp(ms: Long): String {
        val totalSeconds = max(0, ms / 1000)
        return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
    }

    fun approximateMinutes(ms: Long): String {
        if (ms <= 0) return "0 min"
        val minutes = max(1, (ms / 60000.0).roundToInt())
        return "$minutes min"
    }

    fun srtTime(ms: Long): String {
        val safe = max(0, ms)
        val h = safe / 3600000
        val m = (safe % 3600000) / 60000
        val s = (safe % 60000) / 1000
        val millis = safe % 1000
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, millis)
    }

    fun vttTime(ms: Long): String = srtTime(ms).replace(',', '.')
}

object Ulid {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private val random = SecureRandom()

    fun new(): String {
        val timeChars = CharArray(10)
        var t = System.currentTimeMillis()
        for (i in 9 downTo 0) {
            timeChars[i] = ALPHABET[(t and 31L).toInt()]
            t = t ushr 5
        }
        val bytes = ByteArray(10).also(random::nextBytes)
        val value = java.math.BigInteger(1, bytes)
        val randomChars = CharArray(16)
        var v = value
        for (i in 15 downTo 0) {
            randomChars[i] = ALPHABET[(v and java.math.BigInteger.valueOf(31)).toInt()]
            v = v.shiftRight(5)
        }
        return String(timeChars) + String(randomChars)
    }
}

fun slugify(value: String): String =
    value.lowercase(Locale.US)
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
        .take(28)
        .ifBlank { "recording" }

fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000 -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
    bytes >= 1_000 -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
    else -> "$bytes B"
}
