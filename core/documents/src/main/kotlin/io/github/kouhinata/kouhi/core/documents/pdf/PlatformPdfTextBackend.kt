package io.github.kouhinata.kouhi.core.documents.pdf

import androidx.annotation.RequiresApi
import java.io.File

/** Android 15 and newer: the system PDF engine reads the text. */
@RequiresApi(35)
class PlatformPdfTextBackend(private val file: File) : PdfTextBackend {
    override fun open(password: String?): PdfTextSession {
        val renderer = openPlatformRenderer(file, password)
        return object : PdfTextSession {
            override val pageCount = renderer.pageCount

            override fun readPage(index: Int): PageText = renderer.openPage(index).use { page ->
                val width = page.width.toFloat()
                val height = page.height.toFloat()
                val text = StringBuilder()
                val boxes = mutableListOf<TextBox>()
                for (content in page.textContents) {
                    if (text.isNotEmpty()) text.append('\n')
                    val start = text.length
                    text.append(content.text)
                    content.bounds.forEach {
                        boxes += TextBox(start, text.length, PageRect(it.left / width, it.top / height, it.right / width, it.bottom / height))
                    }
                }
                PageText(index, text.toString(), boxes)
            }

            override fun close() = renderer.close()
        }
    }
}
