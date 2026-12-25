package io.github.kouhinata.kouhi.core.documents.importing

import io.github.kouhinata.kouhi.core.documents.pdf.PdfProblem

/** Plain reasons an imported file may be left out of the library (FR-001, K-09). */
sealed interface ImportFailure {
    data object EmptyFile : ImportFailure
    data class UnsupportedFormat(val extension: String?) : ImportFailure
    data class Damaged(val format: String) : ImportFailure
    data class DrmProtected(val format: String) : ImportFailure
    data class EmptyArchive(val format: String) : ImportFailure
    data class ArchiveNotSupported(val format: String) : ImportFailure
    data class ContainerNotSupported(val format: String) : ImportFailure
    data class CopyFailed(val detail: String?) : ImportFailure
    data object PermissionDenied : ImportFailure
    data class Pdf(val problem: PdfProblem) : ImportFailure
    data class NoVideoTrack(val format: String) : ImportFailure
    data class VideoUnreadable(val format: String) : ImportFailure
    data class NotText(val format: String) : ImportFailure
    data object OutOfMemory : ImportFailure
    data class TooLarge(val format: String) : ImportFailure
    data class Unreadable(val detail: String?) : ImportFailure
    data object LibrarySaveFailed : ImportFailure
    data class SameAsPicked(val otherName: String) : ImportFailure
    data object DuplicateCheckFailed : ImportFailure
}

class ImportProblemException(val failure: ImportFailure) : Exception(failure.toString())
