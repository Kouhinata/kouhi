package io.github.kouhinata.kouhi.core.documents.importing

import android.content.Context
import android.content.res.Resources
import io.github.kouhinata.kouhi.core.documents.R
import io.github.kouhinata.kouhi.core.documents.pdf.message

/** Turns a failure into a plain sentence for the library's failure list. */
fun ImportFailure.message(context: Context): String = message(context.resources)

/** Resource-based variant for Compose, where [Resources] follows configuration changes. */
fun ImportFailure.message(resources: Resources): String = when (this) {
    ImportFailure.EmptyFile -> resources.getString(R.string.import_failure_empty)
    is ImportFailure.UnsupportedFormat ->
        if (extension.isNullOrBlank()) {
            resources.getString(R.string.import_failure_unknown_no_extension)
        } else {
            resources.getString(R.string.import_failure_unknown_extension, extension)
        }
    is ImportFailure.Damaged -> resources.getString(R.string.import_failure_damaged, format)
    is ImportFailure.DrmProtected -> resources.getString(R.string.import_failure_drm, format)
    is ImportFailure.EmptyArchive -> resources.getString(R.string.import_failure_empty_archive, format)
    is ImportFailure.ArchiveNotSupported -> resources.getString(R.string.import_failure_archive, format)
    is ImportFailure.ContainerNotSupported -> resources.getString(R.string.import_failure_container, format)
    is ImportFailure.CopyFailed ->
        if (detail.isNullOrBlank()) {
            resources.getString(R.string.import_failure_copy_generic)
        } else {
            resources.getString(R.string.import_failure_copy, detail)
        }
    ImportFailure.PermissionDenied -> resources.getString(R.string.import_failure_permission)
    is ImportFailure.Pdf -> problem.message(resources)
    is ImportFailure.NoVideoTrack -> resources.getString(R.string.import_failure_no_video, format)
    is ImportFailure.VideoUnreadable -> resources.getString(R.string.import_failure_video_unreadable, format)
    is ImportFailure.NotText -> resources.getString(R.string.import_failure_not_text, format)
    ImportFailure.OutOfMemory -> resources.getString(R.string.import_failure_out_of_memory)
    is ImportFailure.TooLarge -> resources.getString(R.string.import_failure_too_large, format)
    is ImportFailure.Unreadable ->
        if (detail.isNullOrBlank()) {
            resources.getString(R.string.import_failure_unreadable_generic)
        } else {
            resources.getString(R.string.import_failure_unreadable, detail)
        }
    ImportFailure.LibrarySaveFailed -> resources.getString(R.string.import_failure_library_save)
    is ImportFailure.SameAsPicked -> resources.getString(R.string.import_failure_same_as_picked, otherName)
    ImportFailure.DuplicateCheckFailed -> resources.getString(R.string.import_failure_duplicate_check)
}
