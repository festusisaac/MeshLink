package app.meshlink.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val MS_PER_DAY = 86_400_000L

actual fun epochMillis(): Long = System.currentTimeMillis()

actual fun formatClockTime(epochMs: Long, withSeconds: Boolean): String {
    val pattern = if (withSeconds) "HH:mm:ss" else "H:mm"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(epochMs))
}

actual fun formatShortDate(epochMs: Long): String =
    SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(epochMs))

actual fun localDayNumber(epochMs: Long): Long =
    Math.floorDiv(epochMs + TimeZone.getDefault().getOffset(epochMs), MS_PER_DAY)
