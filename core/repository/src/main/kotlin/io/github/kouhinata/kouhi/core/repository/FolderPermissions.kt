package io.github.kouhinata.kouhi.core.repository

import java.io.ByteArrayOutputStream
import java.util.Locale

/** A document-tree URI reduced to its authority and decoded tree id (T-109/T-110). */
data class FolderTreeRef(
    val authority: String,
    val treeId: String,
) {
    /** Normalised key: authority ignores case, the tree id stays exact. */
    val key: String get() = "${authority.lowercase(Locale.ROOT)}|$treeId"
}

/** Decodes percent-encoded UTF-8 once; malformed `%` stays as written (T-110). */
fun percentDecodeFolderValue(value: String): String {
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

/**
 * Extracts the tree a `content://<authority>/tree/<treeId>/document/<docId>` location or
 * `content://<authority>/tree/<treeId>` permission belongs to (T-109/T-110).
 */
fun folderTreeOf(uriOrLocation: String?): FolderTreeRef? {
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
    val treeId = percentDecodeFolderValue(segments[2])
    if (treeId.isEmpty()) return null
    return FolderTreeRef(authority = authority, treeId = treeId)
}

/**
 * Picks persisted tree permissions that can be released now (same rule as T-110):
 * the tree is one held/candidate, no remaining library title lives in it, and no folder
 * import is still running on it. Held permissions that are not tree grants are left alone.
 */
fun treePermissionsToRelease(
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

/**
 * Folder-permission rule after a successful restore (T-109 owner note 2): every persisted
 * tree grant no restored title uses is released; grants still used (or on a running import)
 * stay. Grants that are not tree URIs are never touched.
 */
fun folderPermissionsToReleaseAfterRestore(
    heldPermissionUris: Iterable<String?>,
    restoredItemLocations: Iterable<String?>,
    activeRunLocations: Iterable<String?> = emptyList(),
): List<String> {
    val held = heldPermissionUris.toList()
    val candidates = held.mapNotNull { folderTreeOf(it) }
    return treePermissionsToRelease(
        heldPermissionUris = held,
        candidateTrees = candidates,
        remainingItemLocations = restoredItemLocations,
        activeRunLocations = activeRunLocations,
    )
}
