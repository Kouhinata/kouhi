package io.github.kouhinata.kouhi.feature.detail

import io.github.kouhinata.kouhi.core.database.ItemDetailRow
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.floor

/** How a stored location reads on the Title details sheet (FR-006, T-108). */
sealed interface ItemLocation {
    /** A file Kouhi copied into its own imports folder, including pasted text. */
    data object InsideKouhi : ItemLocation

    /** A decoded, readable path for a read-in-place file; never a URI or internal app path. */
    data class ReadablePath(val path: String) : ItemLocation
}

/** The fact rows Title details can show, in display order (FR-006, T-108). */
enum class DetailFactLabel {
    FORMAT,
    SIZE,
    LOCATION,
    SOURCE,
    ADDED,
    PROGRESS,
}

/** One fact in the Title details card; missing fields never become a fact. */
sealed interface ItemDetailsFact {
    val label: DetailFactLabel

    data class Text(
        override val label: DetailFactLabel,
        val value: String,
    ) : ItemDetailsFact

    data class Location(val location: ItemLocation) : ItemDetailsFact {
        override val label: DetailFactLabel get() = DetailFactLabel.LOCATION
    }

    data class Progress(val percent: Int) : ItemDetailsFact {
        override val label: DetailFactLabel get() = DetailFactLabel.PROGRESS
    }
}

/** Everything the Title details sheet shows: title, optional byline and the present facts. */
data class ItemDetailsUi(
    val id: Long,
    val title: String,
    val author: String?,
    val facts: List<ItemDetailsFact>,
)

/** Uppercases the stored format code; a missing or blank format is left out (T-108). */
internal fun formatDetailFormat(format: String?): String? =
    format?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT)

/**
 * Human-readable 1024-based size: whole bytes under 1 KB, then KB, MB or GB with one
 * decimal (T-108). Missing or negative sizes are left out; zero stays an honest "0 B".
 */
internal fun formatDetailSize(bytes: Long?): String? {
    if (bytes == null || bytes < 0L) return null
    if (bytes < 1024L) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB")
    var value = bytes / 1024.0
    var unit = 0
    var tenths = roundTenths(value)
    while (unit < units.lastIndex && tenths >= 10240L) {
        value /= 1024.0
        unit++
        tenths = roundTenths(value)
    }
    return "${tenths / 10}.${tenths % 10} ${units[unit]}"
}

private fun roundTenths(value: Double): Long = floor(value * 10.0 + 0.5).toLong()

/**
 * Whole percent (0..100) from the stored 0..1 fraction, rounded half up (T-108).
 * A stored 0.0 stays 0; a missing, NaN or infinite fraction returns null so Progress is omitted.
 */
internal fun formatDetailProgress(percent: Double?): Int? {
    if (percent == null || !percent.isFinite()) return null
    val clamped = percent.coerceIn(0.0, 1.0)
    return floor(clamped * 100.0 + 0.5).toInt().coerceIn(0, 100)
}

/** Stored instant as a localized date and time in the given locale and time zone (T-108). */
internal fun formatDetailAdded(
    addedAt: Long,
    locale: Locale = Locale.getDefault(),
    timeZone: TimeZone = TimeZone.getDefault(),
): String {
    val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
    format.timeZone = timeZone
    return format.format(Date(addedAt))
}

/**
 * Reads a stored location for display (T-108): a Kouhi-owned copy reads "Inside Kouhi";
 * a read-in-place document URI shows its decoded readable path (e.g. Books/Sub/File.epub);
 * internal app paths, raw URIs and unknown schemes are never shown.
 */
internal fun resolveDetailLocation(location: String?, importsDirectory: File): ItemLocation? {
    val trimmed = location?.trim()
    if (trimmed.isNullOrEmpty()) return null
    if (isOwnedKouhiFile(trimmed, importsDirectory)) return ItemLocation.InsideKouhi
    if (trimmed.startsWith("content://", ignoreCase = true)) {
        return resolveContentLocation(trimmed, importsDirectory)
    }
    if (trimmed.startsWith("file://", ignoreCase = true)) {
        return resolveFileUriLocation(trimmed, importsDirectory)
    }
    if (trimmed.contains("://")) return null
    val raw = File(trimmed)
    if (!raw.isAbsolute) return null
    return readableStoredPath(trimmed)?.let(ItemLocation::ReadablePath)
}

/** Mirrors the ownership check used when deleting copies: canonical path inside imports (T-108). */
private fun isOwnedKouhiFile(location: String?, ownedDirectory: File): Boolean {
    if (location.isNullOrBlank() || location.contains("://")) return false
    val raw = File(location)
    if (!raw.isAbsolute) return false
    val dir = try {
        ownedDirectory.canonicalFile
    } catch (_: Exception) {
        return false
    }
    val file = try {
        raw.canonicalFile
    } catch (_: Exception) {
        return false
    }
    return file != dir && file.path.startsWith(dir.path + File.separator)
}

private fun resolveContentLocation(uri: String, importsDirectory: File): ItemLocation? {
    val withoutQuery = uri.substringBefore('?').substringBefore('#')
    val rest = withoutQuery.substring("content://".length)
    val slash = rest.indexOf('/')
    if (slash <= 0) return null
    val path = rest.substring(slash)
    val marker = "/document/"
    val markerIndex = path.indexOf(marker, ignoreCase = true)
    if (markerIndex < 0) return null
    val encodedDocId = path.substring(markerIndex + marker.length)
    if (encodedDocId.isEmpty()) return null
    val decodedDocId = percentDecode(encodedDocId)
    if (decodedDocId.isBlank()) return null
    val colon = decodedDocId.indexOf(':')
    val rawPath = if (colon >= 0) decodedDocId.substring(colon + 1) else decodedDocId
    if (rawPath.isBlank()) return null
    val normalized = rawPath.replace('\\', '/').trim()
    if (normalized.startsWith("/") && isOwnedKouhiFile(normalized, importsDirectory)) {
        return ItemLocation.InsideKouhi
    }
    return readableStoredPath(normalized)?.let(ItemLocation::ReadablePath)
}

private fun resolveFileUriLocation(uri: String, importsDirectory: File): ItemLocation? {
    val withoutQuery = uri.substringBefore('?').substringBefore('#')
    var rest = withoutQuery.substring("file://".length)
    if (rest.startsWith("localhost/", ignoreCase = true)) {
        rest = rest.substring("localhost".length)
    }
    if (!rest.startsWith("/")) return null
    val decoded = percentDecode(rest)
    if (isOwnedKouhiFile(decoded, importsDirectory)) return ItemLocation.InsideKouhi
    return readableStoredPath(decoded)?.let(ItemLocation::ReadablePath)
}

/** Turns a decoded file path into a readable relative path; never internal app data. */
private fun readableStoredPath(raw: String): String? {
    val normalized = raw.trim().replace('\\', '/')
    if (normalized.isEmpty()) return null
    if (normalized.contains("://")) return null
    if (!normalized.startsWith("/")) {
        // A decoded document id without a volume prefix is already a readable relative path.
        return normalized.trim().takeIf { it.isNotEmpty() }
    }
    val relative = when {
        normalized.startsWith("/storage/emulated/") ->
            normalized.removePrefix("/storage/emulated/").substringAfter('/', "")
        normalized.startsWith("/storage/self/primary/") ->
            normalized.removePrefix("/storage/self/primary/")
        normalized.startsWith("/sdcard/") -> normalized.removePrefix("/sdcard/")
        normalized.startsWith("/storage/") ->
            normalized.removePrefix("/storage/").substringAfter('/', "")
        // Any other absolute path can be an app-internal or private path, so it is never shown.
        else -> ""
    }.trim()
    if (relative.isEmpty()) return null
    return relative
}

/** One decoded pass over percent-encoded document ids (same rules as library folder matching). */
private fun percentDecode(value: String): String {
    if ('%' !in value) return value
    val out = StringBuilder(value.length)
    val bytes = ByteArrayOutputStream()
    fun flushBytes() {
        if (bytes.size() > 0) {
            out.append(bytes.toByteArray().toString(Charsets.UTF_8))
            bytes.reset()
        }
    }
    var index = 0
    while (index < value.length) {
        val ch = value[index]
        if (ch == '%' && index + 2 < value.length) {
            val hi = Character.digit(value[index + 1], 16)
            val lo = Character.digit(value[index + 2], 16)
            if (hi >= 0 && lo >= 0) {
                bytes.write((hi shl 4) or lo)
                index += 3
                continue
            }
        }
        flushBytes()
        out.append(ch)
        index++
    }
    flushBytes()
    return out.toString()
}

/** Turns one stored row into the sheet model, skipping every missing or blank field (T-108). */
internal fun buildItemDetails(
    row: ItemDetailRow,
    importsDirectory: File,
    locale: Locale = Locale.getDefault(),
    timeZone: TimeZone = TimeZone.getDefault(),
): ItemDetailsUi {
    val facts = buildList {
        formatDetailFormat(row.format)?.let { add(ItemDetailsFact.Text(DetailFactLabel.FORMAT, it)) }
        formatDetailSize(row.sizeBytes)?.let { add(ItemDetailsFact.Text(DetailFactLabel.SIZE, it)) }
        resolveDetailLocation(row.location, importsDirectory)?.let { add(ItemDetailsFact.Location(it)) }
        row.sourceName?.takeIf { it.isNotBlank() }?.let {
            add(ItemDetailsFact.Text(DetailFactLabel.SOURCE, it))
        }
        add(
            ItemDetailsFact.Text(
                DetailFactLabel.ADDED,
                formatDetailAdded(row.addedAt, locale, timeZone),
            ),
        )
        formatDetailProgress(row.progressPercent)?.let { add(ItemDetailsFact.Progress(it)) }
    }
    return ItemDetailsUi(
        id = row.id,
        title = row.title,
        author = row.author?.takeIf { it.isNotBlank() },
        facts = facts,
    )
}
