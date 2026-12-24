package io.github.kouhinata.kouhi.core.documents.pdf

import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.IOException

/** Below API 35 a password cannot be passed to the platform, so [password] is rejected there. */
internal fun openPlatformRenderer(file: File, password: String?): PdfRenderer {
    val descriptor = try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    } catch (error: IOException) {
        throw PdfOpenException(PdfProblem.DAMAGED, error.message, error)
    }
    try {
        return if (password != null && Build.VERSION.SDK_INT >= 35) {
            PdfRenderer(descriptor, LoadParams.Builder().setPassword(password).build())
        } else {
            PdfRenderer(descriptor)
        }
    } catch (error: SecurityException) {
        descriptor.close()
        val problem = if (password == null) PdfProblem.PASSWORD_REQUIRED else PdfProblem.WRONG_PASSWORD
        throw PdfOpenException(problem, error.message, error)
    } catch (error: IOException) {
        descriptor.close()
        throw PdfOpenException(PdfProblem.DAMAGED, error.message, error)
    }
}
