package io.github.kouhinata.kouhi.core.repository

import java.io.File
import java.util.Base64
import java.util.UUID

/** The kind of entry an archive path names (T-109). */
internal enum class ArchiveEntryKind {
    MANIFEST,
    DATA,
    IMPORT,
    COVER,
}

/**
 * Checks one archive or manifest entry path before anything is extracted (T-109).
 * Absolute paths, drive letters, backslashes, `.`/`..` segments and empty segments are
 * unsafe; only `manifest`, `data`, `imports/<name>` and `covers/<name>` are allowed.
 */
internal fun archiveEntryKind(path: String): ArchiveEntryKind {
    if (path.isEmpty()) throw BackupValidationException.UnsafePath(path)
    if (path.contains('\\')) throw BackupValidationException.UnsafePath(path)
    if (path.startsWith("/")) throw BackupValidationException.UnsafePath(path)
    if (path.length >= 2 && path[1] == ':') throw BackupValidationException.UnsafePath(path)
    if (path.any { it.code < 0x20 || it == ':' }) throw BackupValidationException.UnsafePath(path)
    val segments = path.split('/')
    if (segments.any { it.isEmpty() || it == "." || it == ".." }) {
        throw BackupValidationException.UnsafePath(path)
    }
    return when {
        segments.size == 1 && segments[0] == "manifest" -> ArchiveEntryKind.MANIFEST
        segments.size == 1 && segments[0] == "data" -> ArchiveEntryKind.DATA
        segments.size == 2 && segments[0] == "imports" -> ArchiveEntryKind.IMPORT
        segments.size == 2 && segments[0] == "covers" -> ArchiveEntryKind.COVER
        else -> throw BackupValidationException.UnknownEntry(path)
    }
}

internal fun validateDataEntryPath(path: String, expectedKind: ArchiveEntryKind) {
    val kind = archiveEntryKind(path)
    if (kind != expectedKind) {
        throw BackupValidationException.Invalid(InvalidReason.OWNED_ENTRY_MISMATCH, path)
    }
}

/**
 * The archive-relative entry for [location] when it is a Kouhi-owned file inside
 * [ownedDirectory]; null for read-in-place URIs, external files and missing paths.
 */
internal fun ownedEntryFor(
    location: String?,
    ownedDirectory: File,
    prefix: String,
): String? {
    val file = ownedKouhiFileIn(location, ownedDirectory) ?: return null
    return "$prefix/${file.name}"
}

/** The file at [location] when it is inside [ownedDirectory], after canonicalizing both. */
internal fun ownedKouhiFileIn(location: String?, ownedDirectory: File): File? {
    if (location.isNullOrBlank() || location.contains("://")) return null
    val raw = File(location)
    if (!raw.isAbsolute) return null
    val dir = try {
        ownedDirectory.canonicalFile
    } catch (_: Exception) {
        return null
    }
    val file = try {
        raw.canonicalFile
    } catch (_: Exception) {
        return null
    }
    if (file == dir || !file.path.startsWith(dir.path + File.separator)) return null
    return file
}

/** Whether a title's location is read in place (counted but its file is not in the archive). */
internal fun isReadInPlace(item: ArchiveItem): Boolean =
    item.locationEntry == null && !item.item.location.isNullOrBlank()

/** Serializes and parses the manifest and data entries of `.kouhibak` (T-109). */
internal object BackupCodec {
    private val urlEncoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
    private val urlDecoder: Base64.Decoder = Base64.getUrlDecoder()

    fun encodeString(value: String?): String =
        if (value == null) "-" else "=" + urlEncoder.encodeToString(value.toByteArray(Charsets.UTF_8))

    fun decodeString(raw: String): String? {
        if (raw == "-") return null
        if (!raw.startsWith("=")) throw IllegalArgumentException("Bad encoded string")
        val encoded = raw.substring(1)
        if (!encoded.all { it.isLetterOrDigit() || it == '-' || it == '_' }) {
            throw IllegalArgumentException("Bad encoded string")
        }
        return try {
            String(urlDecoder.decode(encoded), Charsets.UTF_8)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("Bad encoded string", error)
        }
    }

    private fun encodeLong(value: Long?): String = value?.toString() ?: "-"

    private fun decodeLong(raw: String): Long? =
        if (raw == "-") null else raw.toLongOrNull() ?: throw IllegalArgumentException("Bad number")

    private fun decodeRequiredLong(raw: String): Long =
        raw.toLongOrNull() ?: throw IllegalArgumentException("Bad number")

    private fun decodeInt(raw: String): Int =
        raw.toIntOrNull() ?: throw IllegalArgumentException("Bad number")

    private fun decodeNonNegativeInt(raw: String): Int {
        val value = decodeInt(raw)
        if (value < 0) throw IllegalArgumentException("Negative count")
        return value
    }

    private fun decodeNonNegativeLong(raw: String): Long {
        val value = decodeRequiredLong(raw)
        if (value < 0) throw IllegalArgumentException("Negative size")
        return value
    }

    private fun encodePath(path: String): String = urlEncoder.encodeToString(path.toByteArray(Charsets.UTF_8))

    private fun decodePath(raw: String): String {
        if (!raw.all { it.isLetterOrDigit() || it == '-' || it == '_' }) {
            throw IllegalArgumentException("Bad path")
        }
        return try {
            String(urlDecoder.decode(raw), Charsets.UTF_8)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("Bad path", error)
        }
    }

    fun encodeManifest(manifest: BackupManifest): String = buildString {
        append("KOUHI_BACKUP_MANIFEST\n")
        append("format=1\n")
        append("app_version=${encodeString(manifest.appVersion)}\n")
        append("created_at_ms=${manifest.createdAtMs}\n")
        append("titles=${manifest.counts.titles}\n")
        append("read_in_place=${manifest.counts.readInPlace}\n")
        append("groups=${manifest.counts.groups}\n")
        append("tags=${manifest.counts.tags}\n")
        append("statuses=${manifest.counts.statuses}\n")
        append("settings=${manifest.counts.settings}\n")
        append("covers=${manifest.counts.covers}\n")
        append("copied_files=${manifest.counts.copiedFiles}\n")
        for (entry in manifest.entries.sortedBy { it.path }) {
            append("entry=${entry.sizeBytes}:${entry.sha256}:${encodePath(entry.path)}\n")
        }
    }

    fun decodeManifest(text: String): BackupManifest {
        val lines = text.split('\n').filter { it.isNotEmpty() }
        fun malformed(): Nothing = throw BackupValidationException.Invalid(InvalidReason.MALFORMED_MANIFEST)
        if (lines.firstOrNull() != "KOUHI_BACKUP_MANIFEST") malformed()
        val versionLine = lines.getOrNull(1) ?: malformed()
        if (versionLine != "format=1") {
            val version = versionLine.removePrefix("format=").toIntOrNull()
                ?: throw BackupValidationException.Invalid(InvalidReason.MALFORMED_MANIFEST)
            throw BackupValidationException.UnsupportedFormat(version)
        }
        if (lines.size < 2) malformed()
        if (lines.last().isEmpty()) malformed()
        var appVersion: String? = null
        var createdAt: Long? = null
        var titles: Int? = null
        var readInPlace: Int? = null
        var groups: Int? = null
        var tags: Int? = null
        var statuses: Int? = null
        var settings: Int? = null
        var covers: Int? = null
        var copiedFiles: Int? = null
        val entries = ArrayList<BackupEntry>()
        val keys = HashSet<String>()
        val listed = HashSet<String>()
        try {
            for (index in 2 until lines.size) {
                val line = lines[index]
                if (line.startsWith("entry=")) {
                    val payload = line.substring("entry=".length)
                    val first = payload.indexOf(':')
                    val second = payload.indexOf(':', first + 1)
                    if (first <= 0 || second <= first + 1 || second + 1 >= payload.length) malformed()
                    val size = payload.substring(0, first).toLongOrNull()?.takeIf { it >= 0L } ?: malformed()
                    val sha = payload.substring(first + 1, second)
                    if (sha.length != 64 || !sha.all { it in "0123456789abcdef" }) malformed()
                    val path = try {
                        decodePath(payload.substring(second + 1))
                    } catch (_: IllegalArgumentException) {
                        malformed()
                    }
                    val kind = try {
                        archiveEntryKind(path)
                    } catch (error: BackupValidationException) {
                        throw error
                    }
                    if (kind == ArchiveEntryKind.MANIFEST) {
                        throw BackupValidationException.Invalid(InvalidReason.MALFORMED_MANIFEST)
                    }
                    if (!listed.add(path)) {
                        throw BackupValidationException.Invalid(InvalidReason.DUPLICATE_MANIFEST_ENTRY, path)
                    }
                    entries += BackupEntry(path = path, sizeBytes = size, sha256 = sha)
                    continue
                }
                val equals = line.indexOf('=')
                if (equals <= 0) malformed()
                val key = line.substring(0, equals)
                val value = line.substring(equals + 1)
                if (!keys.add(key)) malformed()
                when (key) {
                    "app_version" -> appVersion = decodeString(value) ?: malformed()
                    "created_at_ms" -> createdAt = decodeNonNegativeLong(value)
                    "titles" -> titles = decodeNonNegativeInt(value)
                    "read_in_place" -> readInPlace = decodeNonNegativeInt(value)
                    "groups" -> groups = decodeNonNegativeInt(value)
                    "tags" -> tags = decodeNonNegativeInt(value)
                    "statuses" -> statuses = decodeNonNegativeInt(value)
                    "settings" -> settings = decodeNonNegativeInt(value)
                    "covers" -> covers = decodeNonNegativeInt(value)
                    "copied_files" -> copiedFiles = decodeNonNegativeInt(value)
                    else -> malformed()
                }
            }
        } catch (error: BackupValidationException) {
            throw error
        } catch (_: IllegalArgumentException) {
            malformed()
        }
        val version = appVersion ?: malformed()
        if (version.isBlank()) malformed()
        return BackupManifest(
            formatVersion = 1,
            appVersion = version,
            createdAtMs = createdAt ?: malformed(),
            counts = BackupCounts(
                titles = titles ?: malformed(),
                readInPlace = readInPlace ?: malformed(),
                groups = groups ?: malformed(),
                tags = tags ?: malformed(),
                statuses = statuses ?: malformed(),
                settings = settings ?: malformed(),
                covers = covers ?: malformed(),
                copiedFiles = copiedFiles ?: malformed(),
            ),
            entries = entries,
        )
    }

    fun encodeData(snapshot: ArchiveSnapshot): String = buildString {
        append("KOUHI_BACKUP_DATA\n")
        append("version=$BACKUP_DATA_VERSION\n")
        append("sort_order=${encodeString(snapshot.librarySortOrder)}\n")
        for (entry in snapshot.items.sortedBy { it.item.id }) {
            val item = entry.item
            append("item")
            append('\t').append(item.id)
            append('\t').append(encodeString(item.title))
            append('\t').append(encodeString(item.author))
            append('\t').append(encodeString(item.otherTitles))
            append('\t').append(encodeString(item.type))
            append('\t').append(encodeString(item.format))
            append('\t').append(encodeString(item.location))
            append('\t').append(encodeString(item.coverPath))
            append('\t').append(encodeLong(item.sizeBytes))
            append('\t').append(encodeString(item.synopsis))
            append('\t').append(encodeLong(item.statusId))
            append('\t').append(item.addedAt)
            append('\t').append(item.updatedAt)
            append('\t').append(encodeString(entry.locationEntry))
            append('\t').append(encodeString(entry.coverEntry))
            append('\n')
        }
        for (group in snapshot.groups.sortedBy { it.id }) {
            append("group")
            append('\t').append(group.id)
            append('\t').append(encodeString(group.name))
            append('\t').append(encodeLong(group.parentId))
            append('\t').append(group.sortOrder)
            append('\t').append(group.createdAt)
            append('\n')
        }
        for (link in snapshot.itemGroups.sortedWith(compareBy({ it.itemId }, { it.groupId }))) {
            append("item_group\t").append(link.itemId).append('\t').append(link.groupId).append('\n')
        }
        for (tag in snapshot.tags.sortedBy { it.id }) {
            append("tag\t").append(tag.id).append('\t').append(encodeString(tag.name)).append('\n')
        }
        for (link in snapshot.itemTags.sortedWith(compareBy({ it.itemId }, { it.tagId }))) {
            append("item_tag\t").append(link.itemId).append('\t').append(link.tagId).append('\n')
        }
        for (status in snapshot.statuses.sortedBy { it.id }) {
            append("status\t")
            append(status.id).append('\t')
            append(encodeString(status.name)).append('\t')
            append(status.sortOrder).append('\n')
        }
        for (setting in snapshot.settings.sortedBy { it.key }) {
            append("setting\t")
            append(encodeString(setting.key)).append('\t')
            append(encodeString(setting.value)).append('\n')
        }
        append("end\n")
    }

    fun decodeData(text: String): ArchiveSnapshot {
        val lines = text.split('\n').filter { it.isNotEmpty() }
        fun malformed(): Nothing = throw BackupValidationException.Invalid(InvalidReason.MALFORMED_DATA)
        if (lines.firstOrNull() != "KOUHI_BACKUP_DATA") malformed()
        val versionLine = lines.getOrNull(1) ?: malformed()
        if (!versionLine.startsWith("version=")) malformed()
        val version = versionLine.removePrefix("version=").toIntOrNull() ?: malformed()
        if (version > BACKUP_DATA_VERSION) {
            throw BackupValidationException.Invalid(InvalidReason.UNSUPPORTED_DATA_VERSION)
        }
        if (version != BACKUP_DATA_VERSION) malformed()
        val sortLine = lines.getOrNull(2) ?: malformed()
        if (!sortLine.startsWith("sort_order=")) malformed()
        var sortOrder: String? = null
        val items = ArrayList<ArchiveItem>()
        val groups = ArrayList<BackupGroup>()
        val itemGroups = ArrayList<BackupItemGroup>()
        val tags = ArrayList<BackupTag>()
        val itemTags = ArrayList<BackupItemTag>()
        val statuses = ArrayList<BackupStatus>()
        val settings = ArrayList<BackupSetting>()
        try {
            sortOrder = decodeString(sortLine.substring("sort_order=".length))
            var sawEnd = false
            for (index in 3 until lines.size) {
                if (sawEnd) malformed()
                val line = lines[index]
                if (line == "end") {
                    sawEnd = true
                    continue
                }
                val parts = line.split('\t')
                when (parts[0]) {
                    "item" -> {
                        if (parts.size != 16) malformed()
                        items += ArchiveItem(
                            item = BackupItem(
                                id = decodeRequiredLong(parts[1]),
                                title = decodeString(parts[2]) ?: malformed(),
                                author = decodeString(parts[3]),
                                otherTitles = decodeString(parts[4]),
                                type = decodeString(parts[5]) ?: malformed(),
                                format = decodeString(parts[6]),
                                location = decodeString(parts[7]),
                                coverPath = decodeString(parts[8]),
                                sizeBytes = decodeLong(parts[9]),
                                synopsis = decodeString(parts[10]),
                                statusId = decodeLong(parts[11]),
                                addedAt = decodeRequiredLong(parts[12]),
                                updatedAt = decodeRequiredLong(parts[13]),
                            ),
                            locationEntry = decodeString(parts[14]),
                            coverEntry = decodeString(parts[15]),
                        )
                    }
                    "group" -> {
                        if (parts.size != 6) malformed()
                        groups += BackupGroup(
                            id = decodeRequiredLong(parts[1]),
                            name = decodeString(parts[2]) ?: malformed(),
                            parentId = decodeLong(parts[3]),
                            sortOrder = decodeInt(parts[4]),
                            createdAt = decodeRequiredLong(parts[5]),
                        )
                    }
                    "item_group" -> {
                        if (parts.size != 3) malformed()
                        itemGroups += BackupItemGroup(
                            itemId = decodeRequiredLong(parts[1]),
                            groupId = decodeRequiredLong(parts[2]),
                        )
                    }
                    "tag" -> {
                        if (parts.size != 3) malformed()
                        tags += BackupTag(
                            id = decodeRequiredLong(parts[1]),
                            name = decodeString(parts[2]) ?: malformed(),
                        )
                    }
                    "item_tag" -> {
                        if (parts.size != 3) malformed()
                        itemTags += BackupItemTag(
                            itemId = decodeRequiredLong(parts[1]),
                            tagId = decodeRequiredLong(parts[2]),
                        )
                    }
                    "status" -> {
                        if (parts.size != 4) malformed()
                        statuses += BackupStatus(
                            id = decodeRequiredLong(parts[1]),
                            name = decodeString(parts[2]) ?: malformed(),
                            sortOrder = decodeInt(parts[3]),
                        )
                    }
                    "setting" -> {
                        if (parts.size != 3) malformed()
                        settings += BackupSetting(
                            key = decodeString(parts[1]) ?: malformed(),
                            value = decodeString(parts[2]) ?: malformed(),
                        )
                    }
                    else -> malformed()
                }
            }
            if (!sawEnd) malformed()
        } catch (error: BackupValidationException) {
            throw error
        } catch (_: IllegalArgumentException) {
            malformed()
        }
        return ArchiveSnapshot(
            items = items,
            groups = groups,
            itemGroups = itemGroups,
            tags = tags,
            itemTags = itemTags,
            statuses = statuses,
            settings = settings,
            librarySortOrder = sortOrder,
        )
    }

    /** Checks rows, links and owned references in [snapshot] against [manifest]. */
    fun validateSnapshot(snapshot: ArchiveSnapshot, manifest: BackupManifest) {
        val itemIds = HashSet<Long>()
        val groupIds = HashSet<Long>()
        val tagIds = HashSet<Long>()
        val statusIds = HashSet<Long>()
        for (item in snapshot.items) {
            if (item.item.id <= 0L) throw BackupValidationException.Invalid(InvalidReason.BROKEN_LINK)
            if (!itemIds.add(item.item.id)) {
                throw BackupValidationException.Invalid(InvalidReason.DUPLICATE_ROW)
            }
            val size = item.item.sizeBytes
            if (size != null && size < 0L) {
                throw BackupValidationException.Invalid(InvalidReason.MALFORMED_DATA)
            }
            if (item.item.type !in ALLOWED_ITEM_TYPES) {
                throw BackupValidationException.Invalid(InvalidReason.MALFORMED_DATA)
            }
        }
        for (group in snapshot.groups) {
            if (group.id <= 0L) throw BackupValidationException.Invalid(InvalidReason.BROKEN_LINK)
            if (!groupIds.add(group.id)) {
                throw BackupValidationException.Invalid(InvalidReason.DUPLICATE_ROW)
            }
        }
        val tagNames = HashSet<String>()
        for (tag in snapshot.tags) {
            if (tag.id <= 0L) throw BackupValidationException.Invalid(InvalidReason.BROKEN_LINK)
            if (!tagIds.add(tag.id)) {
                throw BackupValidationException.Invalid(InvalidReason.DUPLICATE_ROW)
            }
            if (!tagNames.add(asciiFold(tag.name))) {
                throw BackupValidationException.Invalid(InvalidReason.DUPLICATE_ROW)
            }
        }
        val statusNames = HashSet<String>()
        for (status in snapshot.statuses) {
            if (status.id <= 0L) throw BackupValidationException.Invalid(InvalidReason.BROKEN_LINK)
            if (!statusIds.add(status.id)) {
                throw BackupValidationException.Invalid(InvalidReason.DUPLICATE_ROW)
            }
            if (!statusNames.add(asciiFold(status.name))) {
                throw BackupValidationException.Invalid(InvalidReason.DUPLICATE_ROW)
            }
        }
        val groupParents = snapshot.groups.associate { it.id to it.parentId }
        for (group in snapshot.groups) {
            val parent = group.parentId ?: continue
            if (parent !in groupIds) {
                throw BackupValidationException.Invalid(InvalidReason.BROKEN_LINK)
            }
            val seen = HashSet<Long>()
            var current: Long? = group.id
            while (current != null) {
                if (!seen.add(current)) {
                    throw BackupValidationException.Invalid(InvalidReason.BROKEN_LINK)
                }
                current = groupParents[current]
            }
        }
        val itemGroupKeys = HashSet<Pair<Long, Long>>()
        for (link in snapshot.itemGroups) {
            if (link.itemId !in itemIds || link.groupId !in groupIds) {
                throw BackupValidationException.Invalid(InvalidReason.BROKEN_LINK)
            }
            if (!itemGroupKeys.add(link.itemId to link.groupId)) {
                throw BackupValidationException.Invalid(InvalidReason.DUPLICATE_ROW)
            }
        }
        val itemTagKeys = HashSet<Pair<Long, Long>>()
        for (link in snapshot.itemTags) {
            if (link.itemId !in itemIds || link.tagId !in tagIds) {
                throw BackupValidationException.Invalid(InvalidReason.BROKEN_LINK)
            }
            if (!itemTagKeys.add(link.itemId to link.tagId)) {
                throw BackupValidationException.Invalid(InvalidReason.DUPLICATE_ROW)
            }
        }
        for (item in snapshot.items) {
            val statusId = item.item.statusId ?: continue
            if (statusId !in statusIds) {
                throw BackupValidationException.Invalid(InvalidReason.BROKEN_LINK)
            }
        }
        val settingKeys = HashSet<String>()
        for (setting in snapshot.settings) {
            if (setting.key.isBlank()) {
                throw BackupValidationException.Invalid(InvalidReason.MALFORMED_DATA)
            }
            if (!settingKeys.add(setting.key)) {
                throw BackupValidationException.Invalid(InvalidReason.DUPLICATE_ROW)
            }
        }

        val manifestOwnerEntries = manifest.entries
            .filter { it.path.startsWith("imports/") || it.path.startsWith("covers/") }
            .mapTo(HashSet()) { it.path }
        val referenced = HashSet<String>()
        for (archived in snapshot.items) {
            archived.locationEntry?.let { path ->
                validateDataEntryPath(path, ArchiveEntryKind.IMPORT)
                if (path !in manifestOwnerEntries) {
                    throw BackupValidationException.Invalid(InvalidReason.OWNED_ENTRY_MISMATCH, path)
                }
                referenced += path
            }
            archived.coverEntry?.let { path ->
                validateDataEntryPath(path, ArchiveEntryKind.COVER)
                if (path !in manifestOwnerEntries) {
                    throw BackupValidationException.Invalid(InvalidReason.OWNED_ENTRY_MISMATCH, path)
                }
                referenced += path
            }
        }
        val unreferenced = manifestOwnerEntries.firstOrNull { it !in referenced }
        if (unreferenced != null) {
            throw BackupValidationException.Invalid(InvalidReason.UNREFERENCED_FILE, unreferenced)
        }
        if (!manifest.entries.any { it.path == "data" }) {
            throw BackupValidationException.Invalid(InvalidReason.MALFORMED_MANIFEST)
        }
        val counts = countsFor(snapshot, manifest.entries)
        if (counts != manifest.counts) {
            throw BackupValidationException.Invalid(InvalidReason.COUNT_MISMATCH)
        }
    }

    fun countsFor(snapshot: ArchiveSnapshot, entries: List<BackupEntry>): BackupCounts =
        BackupCounts(
            titles = snapshot.items.size,
            readInPlace = snapshot.items.count(::isReadInPlace),
            groups = snapshot.groups.size,
            tags = snapshot.tags.size,
            statuses = snapshot.statuses.size,
            settings = snapshot.settings.size,
            covers = entries.count { it.path.startsWith("covers/") },
            copiedFiles = entries.count { it.path.startsWith("imports/") },
        )

    private val ALLOWED_ITEM_TYPES = setOf("book", "comic", "video")

    /** Mirrors SQLite's built-in NOCASE collation, which folds only ASCII A–Z. */
    private fun asciiFold(value: String): String = buildString(value.length) {
        for (ch in value) {
            if (ch in 'A'..'Z') append((ch.code + 32).toChar()) else append(ch)
        }
    }

    /** True when [backupVersion] is a strictly newer dotted numeric version than [current]. */
    fun isVersionNewer(backupVersion: String, currentVersion: String): Boolean {
        val backup = parseVersion(backupVersion) ?: return false
        val current = parseVersion(currentVersion) ?: return false
        val length = maxOf(backup.size, current.size)
        for (index in 0 until length) {
            val left = backup.getOrElse(index) { 0 }
            val right = current.getOrElse(index) { 0 }
            if (left != right) return left > right
        }
        return false
    }

    private fun parseVersion(version: String): List<Int>? {
        val core = version.trim().removePrefix("v").substringBefore('-').substringBefore('+')
        if (core.isEmpty()) return null
        val parts = core.split('.')
        if (parts.any { part -> part.isEmpty() || part.any { !it.isDigit() } }) return null
        return parts.map { it.toIntOrNull() ?: return null }
    }
}

/** Default archive name with local date and minute (T-109). */
object BackupNaming {
    fun defaultFileName(
        createdAtMs: Long,
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ): String {
        val time = java.time.Instant.ofEpochMilli(createdAtMs).atZone(zone)
        val stamp = java.time.format.DateTimeFormatter
            .ofPattern("yyyy-MM-dd-HHmm", java.util.Locale.ROOT)
            .format(time)
        return "kouhi-backup-$stamp.kouhibak"
    }
}

/** A fresh owned-file name that keeps a safe extension from the archive entry (T-109). */
internal fun freshOwnedName(
    archiveEntry: String,
    baseId: String = UUID.randomUUID().toString(),
): String {
    val original = archiveEntry.substringAfterLast('/')
    val dot = original.lastIndexOf('.')
    val extension = if (dot > 0 && dot < original.length - 1) original.substring(dot + 1) else ""
    val safe = extension.length in 1..12 && extension.all { it.isLetterOrDigit() }
    return if (safe) "$baseId.$extension" else baseId
}
