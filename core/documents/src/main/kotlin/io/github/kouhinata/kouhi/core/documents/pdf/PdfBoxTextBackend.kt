package io.github.kouhinata.kouhi.core.documents.pdf

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import io.github.kouhinata.kouhi.core.model.PageRect
import io.github.kouhinata.kouhi.core.model.TextBox
import java.io.File
import java.io.StringWriter

/** Android 8 to 14. */
class PdfBoxTextBackend(private val context: Context, private val file: File) : PdfTextBackend {
    override fun open(password: String?): PdfTextSession {
        val document = PdfBoxDocuments.load(context, file, password)
        return object : PdfTextSession {
            override val pageCount = document.numberOfPages
            override fun readPage(index: Int) = read(document, index)
            override fun close() = document.close()
        }
    }

    private fun read(document: PDDocument, index: Int): PageText {
        val page = document.getPage(index)
        val turned = page.rotation % 180 != 0
        val width = if (turned) page.cropBox.height else page.cropBox.width
        val height = if (turned) page.cropBox.width else page.cropBox.height
        val sink = StringWriter()
        val boxes = mutableListOf<TextBox>()
        val stripper = object : PDFTextStripper() {
            override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
                val start = sink.buffer.length
                super.writeString(text, textPositions)
                if (textPositions.isEmpty()) return
                val left = textPositions.minOf { it.xDirAdj }
                val right = textPositions.maxOf { it.xDirAdj + it.widthDirAdj }
                val bottom = textPositions.maxOf { it.yDirAdj }
                val top = textPositions.minOf { it.yDirAdj - it.heightDir }
                boxes += TextBox(start, start + text.length, PageRect(left / width, top / height, right / width, bottom / height))
            }
        }
        stripper.startPage = index + 1
        stripper.endPage = index + 1
        stripper.lineSeparator = "\n"
        stripper.writeText(document, sink)
        return PageText(index, sink.toString().trimEnd('\n'), boxes)
    }
}
