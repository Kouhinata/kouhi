package io.github.kouhinata.kouhi.core.documents.audit

import io.github.kouhinata.kouhi.core.documents.html.HtmlDocumentProvider
import io.github.kouhinata.kouhi.core.documents.html.MhtmlDocumentProvider
import io.github.kouhinata.kouhi.core.documents.markdown.MarkdownDocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProvider
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.ImageBlock
import io.github.kouhinata.kouhi.core.model.InlineStyle
import io.github.kouhinata.kouhi.core.model.RubySpan
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextBlockKind
import io.github.kouhinata.kouhi.core.model.TextSpan
import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuditT206Test {
    private class Bytes(override val name: String, private val data: ByteArray) : DocumentSource {
        override fun sizeBytes(): Long = data.size.toLong()
        override fun open(): InputStream = ByteArrayInputStream(data)
    }

    private fun open(provider: DocumentProvider, name: String, data: ByteArray): Document =
        provider.open(Bytes(name, data), null)

    private fun md(text: String) = open(MarkdownDocumentProvider(), "a.md", text.toByteArray())
    private fun html(text: String) = open(HtmlDocumentProvider(), "a.html", text.toByteArray())
    private fun mhtml(text: String) =
        open(MhtmlDocumentProvider(), "a.mhtml", text.replace("\n", "\r\n").toByteArray())

    private fun Document.texts() = blocks.filterIsInstance<TextBlock>().map { it.text }
    private fun Document.allText() = texts().joinToString("\n")

    private val mimeHead = "MIME-Version: 1.0\nContent-Type: multipart/related; boundary=\"B\"\n"

    @Test fun f01_lessThanWithoutGreaterThanOpens() {
        for (text in listOf("Five < six.", "I <3 this book", "Use List<String here")) {
            assertEquals(listOf(text), md(text).texts())
        }
    }

    @Test fun f02_wrappedYearStaysInItsParagraph() {
        assertEquals(
            listOf("He was born in 1990. It was cold."),
            md("He was born in\n1990. It was cold.").texts(),
        )
    }

    @Test fun f03_eucKrWithoutCharsetIsReadCorrectly() {
        val line = "황제의 명령을 받은 병사들이 북쪽 성문을 향해 빠르게 움직이기 시작했다."
        val data = "<p>$line</p>".toByteArray(charset("EUC-KR"))
        assertEquals(listOf(line), open(HtmlDocumentProvider(), "a.html", data).texts())
    }

    @Test fun f03_windows1252WithoutCharsetIsReadCorrectly() {
        val line = "café — “quoted”"
        val data = "<p>$line</p>".toByteArray(charset("windows-1252"))
        assertEquals(listOf(line), open(HtmlDocumentProvider(), "a.html", data).texts())
    }

    @Test fun f04_blocksInsideInlineElementsStaySeparate() {
        val link = html("<a href='#x'><div>Chapter One</div><div>The Start</div></a>").allText()
        assertFalse(link, link.contains("OneThe"))
        val span = html("<span><p>First.</p><p>Second.</p></span>").allText()
        assertFalse(span, span.contains("First.Second."))
    }

    @Test fun f05_altTextSurvivesAMissingPicture() {
        val markdown = md("See ![the map](map.png) here.").allText()
        assertTrue(markdown, markdown.contains("the map"))
        val page = html("<p>A <img src='x.png' alt='red dragon'> flew.</p>").allText()
        assertTrue(page, page.contains("red dragon"))
    }

    @Test fun f06_deeplyNestedQuotesDoNotOverflow() {
        try {
            md(">".repeat(20_000) + " x")
        } catch (_: DocumentProblemException) {
            // A plain failure reason is acceptable; a StackOverflowError is not.
        }
    }

    @Test fun f07_missingPictureIsNotReplacedBySameFileName() {
        val doc = mhtml(
            mimeHead + "\n--B\nContent-Type: text/html\nContent-Location: http://a.com/p.html\n\n" +
                "<p>x</p><img src=\"http://a.com/story/1.png\">\n--B\nContent-Type: image/png\n" +
                "Content-Transfer-Encoding: base64\nContent-Location: http://ads.com/banner/1.png\n\n" +
                "iVBORw0KGgoAAAAN\n--B--\n",
        )
        assertTrue(doc.blocks.none { it is ImageBlock })
    }

    @Test fun f08_frontMatterIsNotAHeading() {
        val doc = md("---\ntitle: My Book\nauthor: Me\n---\n\nHi")
        assertTrue(
            doc.blocks.filterIsInstance<TextBlock>()
                .none { it.kind is TextBlockKind.Heading && it.text.startsWith("title:") },
        )
    }

    @Test fun f09_fencedCodeInAListItemStaysCode() {
        val doc = md("- item\n  ```\n  code\n  ```")
        assertTrue(
            doc.blocks.filterIsInstance<TextBlock>()
                .any { it.kind == TextBlockKind.Code && it.text == "code" },
        )
    }

    @Test fun f10_hiddenContentIsNotShown() {
        val doc = html("<p>shown</p><p hidden>secret</p><div style='display:none'>secret2</div>")
        assertEquals(listOf("shown"), doc.texts())
    }

    @Test fun f11_encodedSubjectIsDecodedForTheTitle() {
        val doc = mhtml(
            mimeHead + "Subject: =?utf-8?Q?Caf=C3=A9_Page?=\n\n--B\nContent-Type: text/html\n\n<p>x</p>\n--B--\n",
        )
        assertEquals("Café Page", doc.metadata.title)
    }

    @Test fun f12_unmatchedMarkersDoNotStallTheOpen() {
        val text = ("word *x ".repeat(12) + "\n").repeat(3_000)
        val start = System.nanoTime()
        md(text)
        val millis = (System.nanoTime() - start) / 1_000_000
        assertTrue("took $millis ms", millis < 2_000)
    }

    @Test fun f13_sceneBreakAtTheStartIsNotFrontMatter() {
        val doc = md("---\n\n# Chapter One\n\nShe **ran**.\n\n---\n\nAfter.")
        val blocks = doc.blocks.filterIsInstance<TextBlock>()
        assertEquals(listOf("Chapter One", "She ran.", "After."), blocks.map { it.text })
        assertEquals(
            listOf(TextBlockKind.Heading(1), TextBlockKind.Paragraph, TextBlockKind.Paragraph),
            blocks.map { it.kind },
        )
        assertEquals(listOf(TextSpan(4, 7, InlineStyle(bold = true))), blocks[1].spans)
    }

    @Test fun f14_textAfterAnInlineWrapperBlockIsSeparated() {
        assertEquals(listOf("First.\nSecond."), html("<span><p>First.</p></span>Second.").texts())
        assertEquals(listOf("One.\nTwo."), html("<div><font><p>One.</p></font>Two.</div>").texts())
    }

    @Test fun f15_yamlLookingFirstLineDoesNotMakeFrontMatter() {
        val doc = md("---\nChapter 1: The Beginning\n\nShe **ran**.\n\n---")
        val blocks = doc.blocks.filterIsInstance<TextBlock>()
        assertEquals(listOf("Chapter 1: The Beginning", "She ran."), blocks.map { it.text })
        assertEquals(listOf(TextBlockKind.Paragraph, TextBlockKind.Paragraph), blocks.map { it.kind })
        assertEquals(listOf(TextSpan(4, 7, InlineStyle(bold = true))), blocks[1].spans)
    }

    @Test fun f16_frontMatterMayStartWithAComment() {
        val doc = md("---\n# comment\ntitle: My Book\n---\n\nHi")
        val blocks = doc.blocks.filterIsInstance<TextBlock>()
        assertEquals(listOf("# comment\ntitle: My Book", "Hi"), blocks.map { it.text })
        assertEquals(listOf(TextBlockKind.Paragraph, TextBlockKind.Paragraph), blocks.map { it.kind })
    }

    @Test fun f17_rubyAfterAnInlineWrapperBlockIsSeparated() {
        val blocks = html("<span><p>One.</p></span><ruby>漢<rt>かん</rt></ruby>")
            .blocks.filterIsInstance<TextBlock>()
        assertEquals(1, blocks.size)
        assertEquals("One.\n漢", blocks[0].text)
        assertEquals(listOf(RubySpan(5, 6, "かん")), blocks[0].ruby)
    }

    @Test fun f18_headingBetweenSceneBreaksIsNotFrontMatter() {
        val blocks = md("---\n# Chapter One\n\n---").blocks.filterIsInstance<TextBlock>()
        assertEquals(listOf("Chapter One"), blocks.map { it.text })
        assertEquals(listOf(TextBlockKind.Heading(1)), blocks.map { it.kind })
    }

    @Test fun u1_formFeedDoesNotDamageThePage() {
        assertTrue(html("<p>page one\u000Cpage two</p>").allText().contains("page two"))
    }

    @Test fun u2_controlEntityDoesNotDamageThePage() {
        assertTrue(html("<p>bad &#1; char</p><p>rest</p>").allText().contains("rest"))
    }

    @Test fun u3_oddTagNameDoesNotDamageThePage() {
        assertTrue(html("<p>a</p><x@y>b</x@y>").allText().contains("a"))
    }

    @Test fun u4_veryDeepHtmlDoesNotOverflow() {
        try {
            html("<div>".repeat(20_000) + "deep")
        } catch (_: DocumentProblemException) {
        }
    }
}
