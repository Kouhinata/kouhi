package io.github.kouhinata.kouhi.feature.library

import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.documents.importing.StreamFingerprint

/** Reads the size and SHA-256 of a stored item location, whether a local file or a content URI. */
internal interface StoredContentLocator {
    fun size(location: String): Long?
    fun sha256(location: String): String?
}

/** A picked file candidate; its hash is read only when its size could match an existing item. */
internal data class DuplicateCandidate(
    val pickedIndex: Int,
    val fileName: String,
    val knownSize: Long?,
    val readFingerprint: () -> StreamFingerprint?,
)

/**
 * Finds picked files whose bytes match an item already in the library, in pick order (FR-001).
 * Works for copied items and read-in-place items because [locator] reads either kind of location.
 */
internal fun findDuplicateMatches(
    existing: List<ItemEntity>,
    picked: List<DuplicateCandidate>,
    locator: StoredContentLocator,
    onChecked: (done: Int) -> Unit = {},
): List<DuplicateImportItem> {
    if (existing.isEmpty() || picked.isEmpty()) return emptyList()
    val bySize = HashMap<Long, MutableList<ItemEntity>>()
    for (item in existing) {
        val location = item.location ?: continue
        val size = locator.size(location) ?: item.sizeBytes ?: continue
        if (size <= 0L) continue
        bySize.getOrPut(size) { ArrayList() }.add(item)
    }
    if (bySize.isEmpty()) return emptyList()
    val hashes = HashMap<String, String?>()
    fun hashOf(item: ItemEntity): String? {
        val location = item.location ?: return null
        if (hashes.containsKey(location)) return hashes[location]
        val hash = locator.sha256(location)
        hashes[location] = hash
        return hash
    }
    val matches = ArrayList<DuplicateImportItem>()
    for ((position, candidate) in picked.withIndex()) {
        val knownSize = candidate.knownSize
        if (knownSize == null || bySize.containsKey(knownSize)) {
            val fingerprint = candidate.readFingerprint()
            if (fingerprint != null) {
                val candidates = bySize[fingerprint.size]
                val match = candidates?.firstOrNull { hashOf(it) == fingerprint.sha256 }
                if (match != null) {
                    matches += DuplicateImportItem(
                        pickedIndex = candidate.pickedIndex,
                        fileName = candidate.fileName,
                        existingId = match.id,
                        existingTitle = match.title,
                    )
                }
            }
        }
        onChecked(position + 1)
    }
    return matches
}
