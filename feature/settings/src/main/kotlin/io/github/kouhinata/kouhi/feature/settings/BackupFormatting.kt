package io.github.kouhinata.kouhi.feature.settings

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.floor

/** Formats a byte count for Saved and restore confirmation (T-109); null/negative are omitted. */
fun formatBackupSize(bytes: Long?): String? {
    if (bytes == null || bytes < 0L) return null
    if (bytes < 1024L) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var unitIndex = 0
    var value = bytes.toDouble() / 1024.0
    while (value >= 1024.0 && unitIndex < units.lastIndex) {
        value /= 1024.0
        unitIndex++
    }
    var tenths = floor(value * 10.0 + 0.5).toLong()
    if (tenths >= 10240L && unitIndex < units.lastIndex) {
        unitIndex++
        value /= 1024.0
        tenths = floor(value * 10.0 + 0.5).toLong()
    }
    return String.format(Locale.US, "%d.%d %s", tenths / 10L, tenths % 10L, units[unitIndex])
}

/** Formats a count with ASCII thousands separators, e.g. `1,284`. */
fun formatBackupCount(count: Int): String = String.format(Locale.US, "%,d", count)

/** Formats the manifest creation time as `26 Dec 2026, 09:41` in [zone]. */
fun formatBackupDate(
    createdAtMs: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val formatter = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.UK)
    return formatter.format(Instant.ofEpochMilli(createdAtMs).atZone(zone))
}

/**
 * Trims a system/detail message and drops a trailing period so templates can add their own.
 * Null or blank details fall back to the shared "no reason" resource by the mapper.
 */
internal fun cleanBackupDetail(raw: String?): String? {
    val trimmed = raw?.trim()?.trimEnd('.', ' ')?.trim()
    return trimmed?.takeIf { it.isNotEmpty() }
}

/** True when a failure or one of its causes reports a full disk, used for the free-space hint. */
internal fun isOutOfSpace(error: Throwable): Boolean {
    var current: Throwable? = error
    var depth = 0
    while (current != null && depth < 16) {
        val message = current.message?.lowercase(Locale.ROOT).orEmpty()
        if (
            "no space left on device" in message ||
            "enospc" in message ||
            "disk full" in message
        ) {
            return true
        }
        current = current.cause
        depth++
    }
    return false
}
