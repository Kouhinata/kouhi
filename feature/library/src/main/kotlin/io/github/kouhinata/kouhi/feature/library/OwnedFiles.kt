package io.github.kouhinata.kouhi.feature.library

import java.io.File

/** The file at [location] when it is inside [ownedDirectory], otherwise null. */
internal fun ownedKouhiFile(location: String?, ownedDirectory: File): File? {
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
