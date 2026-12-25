package io.github.kouhinata.kouhi.feature.library

import io.github.kouhinata.kouhi.core.database.entities.ItemEntity
import io.github.kouhinata.kouhi.core.documents.importing.ImportFormat
import io.github.kouhinata.kouhi.core.documents.importing.ImportType
import io.github.kouhinata.kouhi.core.documents.importing.StreamFingerprint
import io.github.kouhinata.kouhi.core.documents.importing.sha256Hex
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID

/** What a tap on Paste produces: the edited text and the cursor placed after the inserted text. */
data class PasteInsertion(
    val text: String,
    val cursor: Int,
)

/** Keeps the single-line Title field to one line by turning line breaks into spaces. */
internal fun pasteTitleInput(title: String): String =
    title.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ')

/**
 * The saved title (FR-003): the typed title trimmed, or the first non-blank line of the
 * text trimmed when the title is blank.
 */
internal fun pasteTitleFromDraft(title: String, text: String): String {
    val typed = pasteTitleInput(title).trim()
    if (typed.isNotEmpty()) return typed
    val lines = text.replace("\r\n", "\n").replace('\r', '\n').lineSequence()
    return lines.map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
}

/** Any character in Title or Text means closing asks before dropping the draft. */
internal fun pasteHasDraft(title: String, text: String): Boolean =
    title.isNotEmpty() || text.isNotEmpty()

/** Text must contain something besides whitespace before it can be imported. */
internal fun pasteCanImport(text: String): Boolean = text.trim().isNotEmpty()

/** Character count shown under the field, formatted the same on every locale (en-US commas). */
internal fun pasteCharacterCount(count: Int): String = String.format(Locale.US, "%,d", count)

/**
 * Inserts [insert] at the cursor (or over the selected range) without touching any other
 * character of [text]; when [selectionStart] and [selectionEnd] are reversed or out of range
 * they are clamped first.
 */
internal fun insertPastedText(
    text: String,
    selectionStart: Int,
    selectionEnd: Int,
    insert: String,
): PasteInsertion {
    val first = selectionStart.coerceIn(0, text.length)
    val second = selectionEnd.coerceIn(0, text.length)
    val start = minOf(first, second)
    val end = maxOf(first, second)
    val updated = buildString(text.length - (end - start) + insert.length) {
        append(text, 0, start)
        append(insert)
        append(text, end, text.length)
    }
    return PasteInsertion(text = updated, cursor = start + insert.length)
}

/** Exact identity of the UTF-8 bytes pasted text will be saved as (FR-003). */
internal fun pastedTextFingerprint(text: String): StreamFingerprint {
    val bytes = text.toByteArray(Charsets.UTF_8)
    return StreamFingerprint(bytes.size.toLong(), sha256Hex(bytes.inputStream()))
}

/** Duplicate candidate for pasted text: its identity is the UTF-8 bytes it will be saved as. */
internal fun pastedTextCandidate(title: String, text: String): DuplicateCandidate {
    val fingerprint = pastedTextFingerprint(text)
    return DuplicateCandidate(
        pickedIndex = 0,
        fileName = title,
        knownSize = fingerprint.size,
        readFingerprint = { fingerprint },
    )
}

/** The Book/TXT row pasted text becomes: no author, group or cover is invented (FR-003). */
internal fun pastedTextItem(title: String, file: File, now: Long): ItemEntity = ItemEntity(
    id = 0L,
    title = title,
    author = null,
    otherTitles = null,
    type = ImportType.BOOK.value,
    format = ImportFormat.TXT.code,
    sourceId = null,
    location = file.absolutePath,
    coverPath = null,
    sizeBytes = file.length(),
    synopsis = null,
    statusId = null,
    addedAt = now,
    updatedAt = now,
)

/**
 * Writes pasted text as a `.txt` file inside [directory] via a `.part` file and a rename,
 * so a failed write never leaves a half-saved book behind.
 */
internal fun writePastedTextFile(
    directory: File,
    bytes: ByteArray,
    id: String = UUID.randomUUID().toString(),
): File {
    if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
        throw IOException("Could not create the imports folder")
    }
    val target = File(directory, "$id.txt")
    val partial = File(directory, "$id.part")
    try {
        partial.outputStream().buffered().use { output -> output.write(bytes) }
        if (!partial.renameTo(target)) throw IOException("Could not move pasted text into place")
        return target
    } catch (error: Throwable) {
        partial.delete()
        throw error
    }
}
