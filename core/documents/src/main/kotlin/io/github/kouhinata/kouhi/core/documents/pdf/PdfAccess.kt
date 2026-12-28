package io.github.kouhinata.kouhi.core.documents.pdf

import android.content.Context
import android.content.res.Resources
import android.os.Build
import io.github.kouhinata.kouhi.core.documents.R
import java.io.File

/** Picks the text path for this Android version. */
fun pdfTextBackend(context: Context, file: File): PdfTextBackend =
    if (Build.VERSION.SDK_INT >= 35) PlatformPdfTextBackend(file) else PdfBoxTextBackend(context, file)

fun PdfProblem.message(context: Context, page: Int? = null): String = message(context.resources, page)

/** Resource-based variant for Compose, where [Resources] follows configuration changes. */
fun PdfProblem.message(resources: Resources, page: Int? = null): String {
    val problem = resources.getString(
        when (this) {
            PdfProblem.PASSWORD_REQUIRED -> R.string.pdf_password_required
            PdfProblem.WRONG_PASSWORD -> R.string.pdf_wrong_password
            PdfProblem.DAMAGED -> R.string.pdf_damaged
            PdfProblem.OUT_OF_MEMORY -> R.string.pdf_out_of_memory
        },
    )
    return if (page == null) problem else resources.getString(R.string.pdf_page_detail, page + 1, problem)
}

/** Null when the text is complete and nothing needs saying. */
fun TextStatus.message(resources: Resources): String? = when (this) {
    TextStatus.COMPLETE -> null
    TextStatus.NO_SEARCHABLE_TEXT -> resources.getString(R.string.pdf_no_text)
    TextStatus.FILE_TOO_LARGE -> resources.getString(R.string.pdf_too_large)
    TextStatus.TIME_LIMIT -> resources.getString(R.string.pdf_time_limit)
}
