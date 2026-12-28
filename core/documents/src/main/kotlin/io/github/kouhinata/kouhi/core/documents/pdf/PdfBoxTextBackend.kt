package io.github.kouhinata.kouhi.core.documents.pdf

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File

/** Android 8 to 14. */
class PdfBoxTextBackend(private val context: Context, private val file: File) : PdfTextBackend {
    override fun open(password: String?): PdfTextSession {
        val document = PdfBoxDocuments.load(context, file, password)
        return object : PdfTextSession {
            override val pageCount = document.numberOfPages
            override fun readPage(index: Int) = readPdfBoxPage(document, index)
            override fun close() = document.close()
        }
    }
}
