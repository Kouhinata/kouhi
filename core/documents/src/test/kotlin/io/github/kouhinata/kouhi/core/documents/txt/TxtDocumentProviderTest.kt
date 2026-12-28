package io.github.kouhinata.kouhi.core.documents.txt

import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.documents.provider.DocumentSource
import io.github.kouhinata.kouhi.core.documents.provider.FileDocumentSource
import io.github.kouhinata.kouhi.core.model.Document
import io.github.kouhinata.kouhi.core.model.DocumentContent
import io.github.kouhinata.kouhi.core.model.DocumentMetadata
import io.github.kouhinata.kouhi.core.model.TextBlock
import io.github.kouhinata.kouhi.core.model.TextBlockKind
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TxtDocumentProviderTest {
    private class BytesSource(
        override val name: String,
        private val bytes: ByteArray,
        private val knownSize: Long? = bytes.size.toLong(),
        private val onOpen: (() -> Unit)? = null,
    ) : DocumentSource {
        override fun sizeBytes(): Long? = knownSize
        override fun open(): InputStream {
            onOpen?.invoke()
            return ByteArrayInputStream(bytes)
        }
    }

    private val provider = TxtDocumentProvider()

    private fun failure(source: DocumentSource, maxBytes: Long? = null): DocumentFailure {
        val opener = if (maxBytes == null) provider else TxtDocumentProvider(maxBytes)
        return assertThrows(DocumentProblemException::class.java) { opener.open(source) }.failure
    }

    private fun textOf(document: Document): String =
        document.blocks.joinToString("") { (it as TextBlock).text }

    @Test fun keepsOriginalTextExactly() {
        val original = "  First line — café, «guillemets»!\r\nSecond\tline  \r\n\r\n\r\n  Third 😀 line.\n\nFourth\n"
        val doc = provider.open(BytesSource("story.txt", original.toByteArray(Charsets.UTF_8)))
        assertEquals(3, doc.blocks.size)
        assertTrue(doc.blocks.all { it is TextBlock && it.kind == TextBlockKind.Paragraph })
        assertEquals(original, textOf(doc))
        assertEquals(
            "  First line — café, «guillemets»!\r\nSecond\tline  \r\n\r\n\r\n",
            (doc.blocks[0] as TextBlock).text,
        )
        assertEquals("  Third 😀 line.\n\n", (doc.blocks[1] as TextBlock).text)
        assertEquals("Fourth\n", (doc.blocks[2] as TextBlock).text)
        assertEquals(DocumentMetadata(), doc.metadata)
        assertTrue(doc.contents.isEmpty())
        assertSame(DocumentContent.None, doc.content)
    }

    @Test fun singleLineAndBlankOnlyTextsKeepEveryCharacter() {
        val one = provider.open(BytesSource("one.txt", "one line".toByteArray(Charsets.UTF_8)))
        assertEquals(1, one.blocks.size)
        assertEquals("one line", textOf(one))

        val blanks = provider.open(BytesSource("blanks.txt", "\n \n\n".toByteArray(Charsets.UTF_8)))
        assertEquals(1, blanks.blocks.size)
        assertEquals("\n \n\n", textOf(blanks))
    }

    @Test fun longTextSplitsAtLineEndsBelowTheBlockCap() {
        val original = buildString {
            for (number in 1..100) {
                append("Line ")
                append(number)
                append(' ')
                append("x".repeat(85))
                append("\r\n")
            }
        }
        val doc = provider.open(BytesSource("long-lines.txt", original.toByteArray(Charsets.UTF_8)))
        val blocks = doc.blocks.map { (it as TextBlock).text }
        assertTrue(blocks.size > 1)
        assertTrue(blocks.all { it.length <= 4_000 })
        assertEquals(original, blocks.joinToString(""))
        assertTrue(blocks.dropLast(1).all { it.endsWith("\r\n") })
    }

    @Test fun longLineSplitsAtSentenceEndsOrSpacesWithoutBreakingSurrogates() {
        val sentences = buildString {
            for (number in 1..3_000) append("Sentence $number ends here. ")
        }
        val sentenceDoc = provider.open(BytesSource("sentences.txt", sentences.toByteArray(Charsets.UTF_8)))
        val sentenceBlocks = sentenceDoc.blocks.map { (it as TextBlock).text }
        assertTrue(sentenceBlocks.size > 1)
        assertTrue(sentenceBlocks.all { it.length <= 32_000 })
        assertEquals(sentences, sentenceBlocks.joinToString(""))
        assertTrue(sentenceBlocks.dropLast(1).all { it.trimEnd().endsWith(".") })

        val words = "word ".repeat(20_000)
        val wordDoc = provider.open(BytesSource("words.txt", words.toByteArray(Charsets.UTF_8)))
        val wordBlocks = wordDoc.blocks.map { (it as TextBlock).text }
        assertTrue(wordBlocks.size > 1)
        assertTrue(wordBlocks.all { it.length <= 32_000 })
        assertEquals(words, wordBlocks.joinToString(""))
        assertTrue(wordBlocks.dropLast(1).all { it.endsWith(" ") })

        val emoji = "a" + "😀".repeat(20_000)
        val emojiDoc = provider.open(BytesSource("emoji.txt", emoji.toByteArray(Charsets.UTF_8)))
        val emojiBlocks = emojiDoc.blocks.map { (it as TextBlock).text }
        assertTrue(emojiBlocks.size > 1)
        assertTrue(emojiBlocks.all { it.length <= 32_000 })
        assertEquals(emoji, emojiBlocks.joinToString(""))
        assertTrue(
            emojiBlocks.all { block ->
                !block.first().isLowSurrogate() && !block.last().isHighSurrogate()
            },
        )
    }

    @Test fun lineLongerThanTheBlockCapStaysInOneBlock() {
        val line = "word ".repeat(2_000)
        val doc = provider.open(BytesSource("one-line.txt", line.toByteArray(Charsets.UTF_8)))
        assertEquals(listOf(line), doc.blocks.map { (it as TextBlock).text })
    }

    @Test fun damagedBytesAreFlaggedAndCleanTextIsNot() {
        val damaged = "A long enough plain line with caf\u00e9 inside it. ".toByteArray(Charsets.UTF_8) +
            byteArrayOf(0xFF.toByte()) + " end".toByteArray(Charsets.UTF_8)
        val doc = provider.open(BytesSource("damaged.txt", damaged))
        assertTrue(doc.damagedText)
        assertTrue((doc.blocks.first() as TextBlock).text.contains('\uFFFD'))

        val clean = provider.open(BytesSource("clean.txt", "caf\u00e9".toByteArray(Charsets.UTF_8)))
        assertTrue(!clean.damagedText)
    }

    @Test fun utf8BomIsDroppedAndTextStaysExact() {
        val body = "héllo\r\nworld"
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + body.toByteArray(Charsets.UTF_8)
        val doc = provider.open(BytesSource("bom.txt", bytes))
        assertEquals(body, textOf(doc))
    }

    @Test fun utf16BomDecodesBothByteOrders() {
        val text = "Line one\r\nLine two — café"
        val le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        val be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + text.toByteArray(Charsets.UTF_16BE)
        assertEquals(text, textOf(provider.open(BytesSource("le.txt", le))))
        assertEquals(text, textOf(provider.open(BytesSource("be.txt", be))))
    }

    @Test fun legacyBytesFallBackToWindows1252() {
        val text = "café — “quoted” 5€"
        val bytes = text.toByteArray(Charset.forName("windows-1252"))
        val doc = provider.open(BytesSource("legacy.txt", bytes))
        assertEquals(text, textOf(doc))
    }

    @Test fun almostValidUtf8DecodesWithReplacementForBadBytesOnly() {
        val before = "Valid UTF-8: 日本語 😀\n"
        val after = "tail with é"
        val bytes = before.toByteArray(Charsets.UTF_8) +
            byteArrayOf(0xFF.toByte()) +
            after.toByteArray(Charsets.UTF_8)
        val doc = provider.open(BytesSource("almost-utf8.txt", bytes))
        assertEquals("$before\uFFFD$after", textOf(doc))
    }

    @Test fun legacyEncodingsAreDetectedAndDecodedExactly() {
        val cases = listOf(
            "Shift_JIS" to "吾輩は猫である。名前はまだ無い。どこで生れたかとんと見当がつかぬ。" +
                "何でも薄暗いじめじめした所でニャーニャー泣いていた事だけは記憶している。",
            "GB18030" to "中华人民共和国是世界上历史最悠久的国家之一，有着光辉灿烂的文化和光荣的革命传统。",
            "Big5" to "中華人民共和國是世界上歷史最悠久的國家之一，有著光輝燦爛的文化和光榮的革命傳統。",
            "EUC-KR" to "안녕하세요. 대한민국은 아시아의 동쪽에 위치한 나라입니다. 오늘 날씨가 정말 좋네요.",
        )
        for ((encoding, original) in cases) {
            val bytes = original.toByteArray(Charset.forName(encoding))
            val doc = provider.open(BytesSource("$encoding.txt", bytes))
            assertEquals(encoding, original, textOf(doc))
        }
    }

    @Test fun ordinaryKoreanEucKrSentencesAreDetectedReliably() {
        val sentences = listOf(
            "황제의 명령을 받은 병사들이 북쪽 성문을 향해 빠르게 움직이기 시작했다.",
            "그날 밤 하늘에는 별이 총총히 빛나고 있었다.",
            "도서관 앞 작은 카페에서 따뜻한 차를 마시며 책을 읽었다.",
            "작은 마을의 아침 풍경은 무척 평화로워 보였다.",
            "그녀는 창밖을 바라보며 조용히 미소를 지었다.",
            "회의가 끝난 뒤 동료들과 함께 점심을 먹으러 나갔다.",
            "서울특별시의 밤거리는 오늘도 활기차게 빛났다.",
        )
        for (original in sentences) {
            val bytes = original.toByteArray(Charset.forName("EUC-KR"))
            val doc = provider.open(BytesSource("korean.txt", bytes))
            assertEquals(original, textOf(doc))
        }
    }

    @Test fun shortChineseEncodingsAreNotConfusedWithHalfWidthKatakana() {
        val simplified = "中文"
        assertEquals(
            simplified,
            textOf(provider.open(BytesSource("short-gb.txt", simplified.toByteArray(Charset.forName("GB18030"))))),
        )
        val traditional = "你好世界"
        assertEquals(
            traditional,
            textOf(provider.open(BytesSource("short-big5.txt", traditional.toByteArray(Charset.forName("Big5"))))),
        )
    }

    @Test fun unknownEncodingFailsInsteadOfGarblingText() {
        assertEquals(
            DocumentFailure.UnsupportedEncoding("TXT", "unrecognized"),
            failure(BytesSource("unknown.txt", byteArrayOf(0x81.toByte()))),
        )
    }

    @Test fun malformedBomTextIsDamagedWithTheReason() {
        val utf8 = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 0xFF.toByte())
        assertEquals(DocumentFailure.Damaged("TXT", "invalid UTF-8 text"), failure(BytesSource("bad.txt", utf8)))
        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x41)
        assertEquals(DocumentFailure.Damaged("TXT", "invalid UTF-16LE text"), failure(BytesSource("bad16.txt", utf16)))
        val utf16be = byteArrayOf(0xFE.toByte(), 0xFF.toByte(), 0x41)
        assertEquals(DocumentFailure.Damaged("TXT", "invalid UTF-16BE text"), failure(BytesSource("bad16be.txt", utf16be)))
    }

    @Test fun utf32BomIsReportedAsUnsupportedEncoding() {
        assertEquals(
            DocumentFailure.UnsupportedEncoding("TXT", "UTF-32"),
            failure(BytesSource("le32.txt", byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0, 0))),
        )
        assertEquals(
            DocumentFailure.UnsupportedEncoding("TXT", "UTF-32"),
            failure(BytesSource("be32.txt", byteArrayOf(0, 0, 0xFE.toByte(), 0xFF.toByte()))),
        )
    }

    @Test fun binaryFilesAreRejected() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D)
        assertEquals(DocumentFailure.NotText("TXT"), failure(BytesSource("fake.txt", png)))
        val bomWithNul = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 0x41, 0, 0x42)
        assertEquals(DocumentFailure.NotText("TXT"), failure(BytesSource("nul.txt", bomWithNul)))
        val nulFreePngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertEquals(DocumentFailure.NotText("TXT"), failure(BytesSource("head.txt", nulFreePngHeader)))
        assertEquals(DocumentFailure.NotText("TXT"), failure(BytesSource("esc.txt", byteArrayOf(0x41, 0x1B, 0x42))))
        val bomWithControl = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 0x41, 0x01, 0x42)
        assertEquals(DocumentFailure.NotText("TXT"), failure(BytesSource("ctl.txt", bomWithControl)))
    }

    @Test fun textWhitespaceControlsAreKept() {
        val original = "Page one\u000CPage two\u000Btail"
        val doc = provider.open(BytesSource("pages.txt", original.toByteArray(Charsets.UTF_8)))
        assertEquals(original, textOf(doc))
    }

    @Test fun emptyFilesAreReported() {
        var opened = false
        val empty = BytesSource("empty.txt", ByteArray(0), knownSize = 0L, onOpen = { opened = true })
        assertEquals(DocumentFailure.EmptyFile("TXT"), failure(empty))
        assertFalse(opened)
        val bomOnly = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        assertEquals(DocumentFailure.EmptyFile("TXT"), failure(BytesSource("bom.txt", bomOnly)))
        assertEquals(DocumentFailure.EmptyFile("TXT"), failure(BytesSource("unknown.txt", ByteArray(0), knownSize = null)))
    }

    @Test fun oversizeFilesStopWithTooLarge() {
        var opened = false
        val known = BytesSource("big.txt", ByteArray(0), knownSize = 5L, onOpen = { opened = true })
        assertEquals(DocumentFailure.TooLarge("TXT"), failure(known, maxBytes = 4))
        assertFalse(opened)
        val unknown = BytesSource("big2.txt", "12345".toByteArray(), knownSize = null)
        assertEquals(DocumentFailure.TooLarge("TXT"), failure(unknown, maxBytes = 4))
        val exact = TxtDocumentProvider(4).open(BytesSource("exact.txt", "1234".toByteArray(), knownSize = null))
        assertEquals("1234", textOf(exact))
    }

    @Test fun sourceFailuresBecomePlainReasons() {
        val missing = object : DocumentSource {
            override val name = "gone.txt"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw FileNotFoundException("gone")
        }
        assertEquals(DocumentFailure.MissingFile, failure(missing))

        val denied = object : DocumentSource {
            override val name = "locked.txt"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw SecurityException("no access")
        }
        assertEquals(DocumentFailure.PermissionDenied, failure(denied))

        val broken = object : DocumentSource {
            override val name = "broken.txt"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw IOException("disk went away")
        }
        assertEquals(DocumentFailure.Unreadable("disk went away"), failure(broken))

        val outOfMemory = object : DocumentSource {
            override val name = "huge.txt"
            override fun sizeBytes(): Long? = null
            override fun open(): InputStream = throw OutOfMemoryError("no memory")
        }
        assertEquals(DocumentFailure.OutOfMemory("TXT"), failure(outOfMemory))
    }

    @Test fun filesOnDiskOpenAndMissingPathsSaySo() {
        val file = File(System.getProperty("java.io.tmpdir"), "kouhi-txt-${UUID.randomUUID()}.txt")
        try {
            file.writeText("From disk\n\nSecond", Charsets.UTF_8)
            val source = FileDocumentSource(file, "disk.txt")
            assertEquals(file, source.fileOrNull)
            val doc = provider.open(source)
            assertEquals("From disk\n\nSecond", textOf(doc))

            val missing = File(file.parentFile, "missing-${UUID.randomUUID()}.txt")
            assertEquals(DocumentFailure.MissingFile, failure(FileDocumentSource(missing, "missing.txt")))
        } finally {
            file.delete()
        }
    }

    @Test fun foldersAreNotReadAsTextFiles() {
        val dir = File(System.getProperty("java.io.tmpdir"), "kouhi-txt-dir-${UUID.randomUUID()}")
        assertTrue(dir.mkdirs())
        try {
            assertEquals(
                DocumentFailure.Unreadable("The location is a folder, not a file."),
                failure(FileDocumentSource(dir, "folder.txt")),
            )
        } finally {
            dir.delete()
        }
    }
}
