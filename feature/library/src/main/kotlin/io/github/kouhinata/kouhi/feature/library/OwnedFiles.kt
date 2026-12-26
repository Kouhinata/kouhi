package io.github.kouhinata.kouhi.feature.library

import io.github.kouhinata.kouhi.core.documents.importing.ownedKouhiFile
import io.github.kouhinata.kouhi.core.documents.importing.percentDecode
import java.io.File
import java.util.Locale

/** The old Kouhi-owned copy to delete after an Update; never a user's original or a URI. */
internal fun replacedKouhiFile(
    oldLocation: String?,
    replacementLocation: String?,
    ownedDirectory: File,
): File? {
    val old = ownedKouhiFile(oldLocation, ownedDirectory) ?: return null
    if (replacementLocation != null) {
        val replacement = ownedKouhiFile(replacementLocation, ownedDirectory)
        if (replacement != null && replacement == old) return null
        if (!replacementLocation.contains("://")) {
            val same = try {
                File(replacementLocation).canonicalFile == old
            } catch (_: Exception) {
                false
            }
            if (same) return null
        }
    }
    return old.takeIf { it.isFile }
}

/** Deletes a replaced Kouhi-owned copy after a successful Update; originals are never touched. */
internal fun deleteReplacedKouhiFile(
    oldLocation: String?,
    replacementLocation: String?,
    ownedDirectory: File,
) {
    val old = replacedKouhiFile(oldLocation, replacementLocation, ownedDirectory) ?: return
    try {
        old.delete()
    } catch (_: Exception) {
    }
}

/** The Kouhi-owned files kept for one library item: its import copy and its cover (T-107). */
internal data class OwnedItemFiles(
    val importCopy: File? = null,
    val cover: File? = null,
) {
    val all: List<File>
        get() = listOfNotNull(importCopy, cover)
}

/**
 * Plans which Kouhi-owned files belong to an item when it is deleted (T-107).
 * Only files inside Kouhi's imports and covers folders qualify; user originals and
 * `content://` read-in-place locations are never included.
 */
internal fun ownedItemFiles(
    location: String?,
    coverPath: String?,
    importsDir: File,
    coversDir: File,
): OwnedItemFiles = OwnedItemFiles(
    importCopy = ownedKouhiFile(location, importsDir)?.takeIf { it.isFile },
    cover = ownedKouhiFile(coverPath, coversDir)?.takeIf { it.isFile },
)

/**
 * Deletes Kouhi's own copies and covers for items removed from the library.
 * Originals and read-in-place files are never touched; failures are ignored so one
 * stubborn file cannot block the rest.
 */
internal fun deleteOwnedItemFiles(files: Iterable<OwnedItemFiles>) {
    for (owned in files) {
        for (file in owned.all) {
            try {
                if (file.isFile) file.delete()
            } catch (_: Exception) {
            }
        }
    }
}

/** A document-tree URI reduced to the authority and decoded tree id for matching (T-110). */
internal data class FolderTreeRef(
    val authority: String,
    val treeId: String,
) {
    /** Normalised key: authority ignores case, the tree id stays exact. */
    val key: String get() = "${authority.lowercase(Locale.ROOT)}|$treeId"
}

/**
 * Extracts the tree a `content://<authority>/tree/<treeId>/document/<docId>` item location or
 * `content://<authority>/tree/<treeId>` permission belongs to (T-110). Percent-encoded ids such
 * as `primary%3ABooks` and `%2F` document ids are decoded once; anything else returns null.
 */
internal fun folderTreeOf(uriOrLocation: String?): FolderTreeRef? {
    val raw = uriOrLocation?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (!raw.startsWith("content://", ignoreCase = true)) return null
    val rest = raw.substring("content://".length)
    val authorityEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }
    if (authorityEnd <= 0) return null
    val authority = rest.substring(0, authorityEnd)
    var path = rest.substring(authorityEnd)
    val queryOrFragment = path.indexOfFirst { it == '?' || it == '#' }
    if (queryOrFragment >= 0) path = path.substring(0, queryOrFragment)
    val segments = path.split('/')
    if (segments.size < 3 || segments[0].isNotEmpty() || segments[1] != "tree") return null
    val treeId = percentDecode(segments[2])
    if (treeId.isEmpty()) return null
    return FolderTreeRef(authority = authority, treeId = treeId)
}

/**
 * Picks the persisted tree permissions that can be released now (T-110): the tree is one this
 * cleanup was asked about ([candidateTrees]), no remaining library item lives in it, and no
 * folder import is still running on it ([activeRunLocations]). Held permissions outside the
 * candidates are never touched, so other persisted grants stay.
 */
internal fun treePermissionsToRelease(
    heldPermissionUris: Iterable<String?>,
    candidateTrees: Iterable<FolderTreeRef>,
    remainingItemLocations: Iterable<String?>,
    activeRunLocations: Iterable<String?> = emptyList(),
): List<String> {
    val used = remainingItemLocations.mapNotNullTo(HashSet()) { folderTreeOf(it)?.key }
    val active = activeRunLocations.mapNotNullTo(HashSet()) { folderTreeOf(it)?.key }
    val candidates = candidateTrees.mapTo(HashSet()) { it.key }
    if (candidates.isEmpty()) return emptyList()
    val release = LinkedHashSet<String>()
    for (held in heldPermissionUris) {
        val raw = held ?: continue
        val tree = folderTreeOf(raw) ?: continue
        if (tree.key in candidates && tree.key !in used && tree.key !in active) release += raw
    }
    return release.toList()
}
