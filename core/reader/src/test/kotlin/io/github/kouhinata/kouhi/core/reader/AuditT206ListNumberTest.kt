package io.github.kouhinata.kouhi.core.reader

import io.github.kouhinata.kouhi.core.documents.markdown.MarkdownDocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class AuditT206ListNumberTest {
    private class Text(private val data: ByteArray) : DocumentSource {
        override val name = "a.md"
        override fun sizeBytes(): Long = data.size.toLong()
        override fun open(): InputStream = ByteArrayInputStream(data)
    }

    @Test fun f02_orderedListKeepsItsOwnNumber() {
        val document = MarkdownDocumentProvider().open(Text("1984. A great year.".toByteArray()), null)
        assertEquals(1984, readerBlocks(document).first().orderedNumber)
    }
}
