package io.github.kouhinata.kouhi.core.documents.provider

/** Plain reasons opening a document may fail; each one tells the reader what happened (FR-010, K-09). */
sealed interface DocumentFailure {
    data object MissingFile : DocumentFailure
    data object PermissionDenied : DocumentFailure
    data class UnsupportedFormat(val extension: String?) : DocumentFailure
    data class EmptyFile(val format: String? = null) : DocumentFailure
    data class Damaged(val format: String, val detail: String? = null) : DocumentFailure
    data class DrmProtected(val format: String) : DocumentFailure
    data class PasswordRequired(val format: String) : DocumentFailure
    data class WrongPassword(val format: String) : DocumentFailure
    data class NotText(val format: String) : DocumentFailure
    data class TooLarge(val format: String) : DocumentFailure
    data class OutOfMemory(val format: String? = null) : DocumentFailure
    data class UnsupportedEncoding(val format: String, val encoding: String) : DocumentFailure
    data class Unreadable(val detail: String? = null) : DocumentFailure
}

class DocumentProblemException(val failure: DocumentFailure, cause: Throwable? = null) :
    Exception(failure.toString(), cause)
