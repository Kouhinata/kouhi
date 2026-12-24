package io.github.kouhinata.kouhi.core.documents.importing

import android.content.Context
import io.github.kouhinata.kouhi.core.documents.R
import io.github.kouhinata.kouhi.core.documents.pdf.message

/** Turns a failure into a plain sentence for the library's failure list. */
fun ImportFailure.message(context: Context): String = when (this) {
    ImportFailure.EmptyFile -> context.getString(R.string.import_failure_empty)
    is ImportFailure.UnsupportedFormat ->
        if (extension.isNullOrBlank()) {
            context.getString(R.string.import_failure_unknown_no_extension)
        } else {
            context.getString(R.string.import_failure_unknown_extension, extension)
        }
    is ImportFailure.Damaged -> context.getString(R.string.import_failure_damaged, format)
    is ImportFailure.DrmProtected -> context.getString(R.string.import_failure_drm, format)
    is ImportFailure.EmptyArchive -> context.getString(R.string.import_failure_empty_archive, format)
    is ImportFailure.ArchiveNotSupported -> context.getString(R.string.import_failure_archive, format)
    is ImportFailure.ContainerNotSupported -> context.getString(R.string.import_failure_container, format)
    is ImportFailure.CopyFailed ->
        if (detail.isNullOrBlank()) {
            context.getString(R.string.import_failure_copy_generic)
        } else {
            context.getString(R.string.import_failure_copy, detail)
        }
    ImportFailure.PermissionDenied -> context.getString(R.string.import_failure_permission)
    is ImportFailure.Pdf -> problem.message(context)
    is ImportFailure.NoVideoTrack -> context.getString(R.string.import_failure_no_video, format)
    is ImportFailure.VideoUnreadable -> context.getString(R.string.import_failure_video_unreadable, format)
    is ImportFailure.NotText -> context.getString(R.string.import_failure_not_text, format)
    ImportFailure.OutOfMemory -> context.getString(R.string.import_failure_out_of_memory)
    is ImportFailure.TooLarge -> context.getString(R.string.import_failure_too_large, format)
    is ImportFailure.Unreadable ->
        if (detail.isNullOrBlank()) {
            context.getString(R.string.import_failure_unreadable_generic)
        } else {
            context.getString(R.string.import_failure_unreadable, detail)
        }
    ImportFailure.LibrarySaveFailed -> context.getString(R.string.import_failure_library_save)
}
