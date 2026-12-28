package io.github.kouhinata.kouhi.core.documents.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import io.github.kouhinata.kouhi.core.model.PageRect
import java.io.StringWriter

/** Reads one page with PdfBox and puts its columns in reading order. */
internal fun readPdfBoxPage(document: PDDocument, index: Int): PageText {
    val page = document.getPage(index)
    val turned = page.rotation % 180 != 0
    val width = if (turned) page.cropBox.height else page.cropBox.width
    val height = if (turned) page.cropBox.width else page.cropBox.height
    val words = mutableListOf<PdfWord>()
    val stripper = object : PDFTextStripper() {
        private val pending = StringBuilder()

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            if (textPositions.isEmpty()) {
                pending.append(text)
                return
            }
            val left = textPositions.minOf { it.xDirAdj }
            val right = textPositions.maxOf { it.xDirAdj + it.widthDirAdj }
            val bottom = textPositions.maxOf { it.yDirAdj }
            val top = textPositions.minOf { it.yDirAdj - it.heightDir }
            words += PdfWord(text, PageRect(left / width, top / height, right / width, bottom / height), pending.toString())
            pending.setLength(0)
        }

        override fun writeWordSeparator() {
            pending.append(wordSeparator)
        }

        override fun writeLineSeparator() {
            pending.append(lineSeparator)
        }
    }
    stripper.startPage = index + 1
    stripper.endPage = index + 1
    stripper.lineSeparator = "\n"
    stripper.writeText(document, StringWriter())
    return PageText(index, orderedTextLayer(words))
}
