package io.github.kouhinata.kouhi.core.documents.txt

import io.github.kouhinata.kouhi.core.documents.provider.DocumentFailure
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProblemException
import io.github.kouhinata.kouhi.core.model.TextBlock
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Decodes TXT bytes without changing any character, then groups lines into paragraph blocks. */
internal object TxtText {
    private const val FORMAT = "TXT"

    fun decode(bytes: ByteArray): String {
        if (startsWith(bytes, 0x00, 0x00, 0xFE, 0xFF) || startsWith(bytes, 0xFF, 0xFE, 0x00, 0x00)) {
            throw DocumentProblemException(DocumentFailure.UnsupportedEncoding(FORMAT, "UTF-32"))
        }
        if (startsWith(bytes, 0xFF, 0xFE)) return decodeWith(bytes, 2, Charsets.UTF_16LE, "UTF-16LE")
        if (startsWith(bytes, 0xFE, 0xFF)) return decodeWith(bytes, 2, Charsets.UTF_16BE, "UTF-16BE")
        if (startsWith(bytes, 0xEF, 0xBB, 0xBF)) return decodeWith(bytes, 3, Charsets.UTF_8, "UTF-8")
        if (bytes.any { it == 0.toByte() }) {
            throw DocumentProblemException(DocumentFailure.NotText(FORMAT))
        }
        return try {
            decodeStrict(bytes, 0, Charsets.UTF_8)
        } catch (_: CharacterCodingException) {
            decodeLegacy(bytes)
        }
    }

    /** True when [text] holds control characters that plain text never uses (NUL, ESC and the like). */
    fun hasBinaryControls(text: String): Boolean = text.any { ch ->
        ch.code < 0x20 && ch != '\t' && ch != '\n' && ch != '\r' && ch != '\u000B' && ch != '\u000C'
    }

    /** Splits [text] before each paragraph start; joining the blocks gives back [text] exactly. */
    fun blocks(text: String): List<TextBlock> {
        if (text.isEmpty()) return emptyList()
        val blocks = ArrayList<TextBlock>()
        var blockStart = 0
        var blankAfterText = false
        var hasText = false
        var pos = 0
        while (pos < text.length) {
            val lineStart = pos
            var contentEnd = lineStart
            while (contentEnd < text.length && text[contentEnd] != '\n' && text[contentEnd] != '\r') contentEnd++
            var lineEnd = contentEnd
            if (lineEnd < text.length) {
                lineEnd += if (text[lineEnd] == '\r' && lineEnd + 1 < text.length && text[lineEnd + 1] == '\n') 2 else 1
            }
            val blank = (lineStart until contentEnd).all { text[it].isWhitespace() }
            if (blank) {
                if (hasText) blankAfterText = true
            } else {
                if (blankAfterText) {
                    blocks += TextBlock(text.substring(blockStart, lineStart))
                    blockStart = lineStart
                    blankAfterText = false
                    hasText = false
                }
                hasText = true
            }
            pos = lineEnd
        }
        if (blockStart < text.length) blocks += TextBlock(text.substring(blockStart))
        return blocks
    }

    private fun decodeWith(bytes: ByteArray, offset: Int, charset: Charset, label: String): String = try {
        decodeStrict(bytes, offset, charset)
    } catch (error: CharacterCodingException) {
        throw DocumentProblemException(DocumentFailure.Damaged(FORMAT, "invalid $label text"), error)
    }

    private fun decodeLegacy(bytes: ByteArray): String {
        val windows1252 = try {
            Charset.forName("windows-1252")
        } catch (_: Exception) {
            null
        }
        if (windows1252 != null) {
            try {
                return decodeStrict(bytes, 0, windows1252)
            } catch (_: CharacterCodingException) {
                // Undefined windows-1252 bytes fall back to ISO-8859-1 below.
            }
        }
        return decodeStrict(bytes, 0, Charsets.ISO_8859_1)
    }

    private fun decodeStrict(bytes: ByteArray, offset: Int, charset: Charset): String {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
    }

    private fun startsWith(bytes: ByteArray, vararg prefix: Int): Boolean {
        if (bytes.size < prefix.size) return false
        for (index in prefix.indices) {
            if ((bytes[index].toInt() and 0xFF) != prefix[index]) return false
        }
        return true
    }
}
