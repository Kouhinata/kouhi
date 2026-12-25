package io.github.kouhinata.kouhi.core.documents.importing

/**
 * Finds files with the same bytes inside one import, so one batch never creates two rows (FR-001).
 * A file is read only when another file in the batch could have its size. Only files that were
 * added are remembered, so a failed file does not block an identical one after it.
 */
class RepeatTracker(sizes: List<Long?>) {
    private val anyUnknown = sizes.any { it == null }
    private val shared = sizes.filterNotNull().groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    private val added = HashMap<StreamFingerprint, String>()

    fun fingerprint(size: Long?, read: () -> StreamFingerprint?): StreamFingerprint? =
        if (anyUnknown || size == null || size in shared) read() else null

    fun earlierName(fingerprint: StreamFingerprint?): String? = fingerprint?.let(added::get)

    fun record(fingerprint: StreamFingerprint?, name: String) {
        if (fingerprint != null) added[fingerprint] = name
    }
}
