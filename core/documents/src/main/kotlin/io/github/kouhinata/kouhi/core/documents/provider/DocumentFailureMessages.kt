package io.github.kouhinata.kouhi.core.documents.provider

import android.content.Context
import android.content.res.Resources
import io.github.kouhinata.kouhi.core.documents.R

/** Turns a failure into a plain sentence for the reader (K-09). */
fun DocumentFailure.message(context: Context): String = message(context.resources)

/** Resource-based variant for Compose, where [Resources] follows configuration changes. */
fun DocumentFailure.message(resources: Resources): String = when (this) {
    DocumentFailure.MissingFile -> resources.getString(R.string.document_failure_missing)
    DocumentFailure.PermissionDenied -> resources.getString(R.string.document_failure_permission)
    is DocumentFailure.UnsupportedFormat ->
        if (extension.isNullOrBlank()) {
            resources.getString(R.string.document_failure_unknown_no_extension)
        } else {
            resources.getString(R.string.document_failure_unknown_extension, extension)
        }
    is DocumentFailure.EmptyFile ->
        if (format.isNullOrBlank()) {
            resources.getString(R.string.document_failure_empty)
        } else {
            resources.getString(R.string.document_failure_empty_format, format)
        }
    is DocumentFailure.Damaged ->
        if (detail.isNullOrBlank()) {
            resources.getString(R.string.document_failure_damaged, format)
        } else {
            resources.getString(R.string.document_failure_damaged_detail, format, detail)
        }
    is DocumentFailure.DrmProtected -> resources.getString(R.string.document_failure_drm, format)
    is DocumentFailure.PasswordRequired -> resources.getString(R.string.document_failure_password_required, format)
    is DocumentFailure.WrongPassword -> resources.getString(R.string.document_failure_wrong_password, format)
    is DocumentFailure.NotText -> resources.getString(R.string.document_failure_not_text, format)
    is DocumentFailure.TooLarge -> resources.getString(R.string.document_failure_too_large, format)
    is DocumentFailure.OutOfMemory ->
        if (format.isNullOrBlank()) {
            resources.getString(R.string.document_failure_out_of_memory)
        } else {
            resources.getString(R.string.document_failure_out_of_memory_format, format)
        }
    is DocumentFailure.UnsupportedEncoding ->
        resources.getString(R.string.document_failure_unsupported_encoding, format, encoding)
    is DocumentFailure.Unreadable ->
        if (detail.isNullOrBlank()) {
            resources.getString(R.string.document_failure_unreadable)
        } else {
            resources.getString(R.string.document_failure_unreadable_detail, detail)
        }
}
