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
