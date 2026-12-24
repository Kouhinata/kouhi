package io.github.kouhinata.kouhi.core.documents.pdf

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.File
import java.io.IOException

internal object PdfBoxDocuments {
    /**
     * A protected document is kept in memory only, so that no decrypted data reaches storage.
     * Others may spill to the app cache to spare memory.
     */
    fun load(context: Context, file: File, password: String?): PDDocument {
        PDFBoxResourceLoader.init(context.applicationContext)
        val memory = if (password == null) {
            MemoryUsageSetting.setupMixed(MAIN_MEMORY).setTempDir(context.cacheDir)
        } else {
            MemoryUsageSetting.setupMainMemoryOnly(PROTECTED_MEMORY)
        }
        try {
            return PDDocument.load(file, password.orEmpty(), memory)
        } catch (error: InvalidPasswordException) {
            val problem = if (password == null) PdfProblem.PASSWORD_REQUIRED else PdfProblem.WRONG_PASSWORD
            throw PdfOpenException(problem, error.message, error)
        } catch (error: IOException) {
            throw PdfOpenException(PdfProblem.DAMAGED, error.message, error)
        } catch (error: OutOfMemoryError) {
            throw PdfOpenException(PdfProblem.OUT_OF_MEMORY, cause = error)
        }
    }

    private const val MAIN_MEMORY = 32L * 1024 * 1024
    private const val PROTECTED_MEMORY = 256L * 1024 * 1024
}
