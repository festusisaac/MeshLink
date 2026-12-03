package app.meshlink.util

/** Current wall-clock time in epoch milliseconds. */
expect fun epochMillis(): Long

/** Local time of day, `9:41` or `09:41:07` with [withSeconds]. */
expect fun formatClockTime(epochMs: Long, withSeconds: Boolean = false): String

/** Short local date, e.g. `Mon 3 Dec`. */
expect fun formatShortDate(epochMs: Long): String

/** Days since the epoch in the local time zone; equal values mean the same calendar day. */
expect fun localDayNumber(epochMs: Long): Long
