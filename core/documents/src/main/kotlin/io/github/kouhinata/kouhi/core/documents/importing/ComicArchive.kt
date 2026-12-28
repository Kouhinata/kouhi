package io.github.kouhinata.kouhi.core.documents.importing

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/* Archive reading shared by import checks (FormatInspector) and the comic document provider. */

internal data class TarEntry(val name: String, val offset: Long, val size: Long, val isDirectory: Boolean)

private const val MAX_TAR_METADATA_BYTES = 1024L * 1024L

internal fun readTarEntries(file: File, format: String): List<TarEntry> {
    if (file.length() < 512) damaged(format)
    val entries = ArrayList<TarEntry>()
    RandomAccessFile(file, "r").use { raf ->
        val header = ByteArray(512)
        var position = 0L
        var gnuLongName: String? = null
        var paxPath: String? = null
        while (position + 512 <= raf.length()) {
            raf.seek(position)
            raf.readFully(header)
            if (header.all { it == 0.toByte() }) break
            val rawName = tarString(header, 0, 100)
            val prefix = tarString(header, 345, 155)
            val headerName = (if (prefix.isEmpty()) rawName else "$prefix/$rawName").trim()
            val size = tarString(header, 124, 12).trim { it <= ' ' || it == '\u0000' }.toLongOrNull(8)
                ?: damaged(format)
            if (size < 0) damaged(format)
            val dataStart = position + 512
            if (dataStart + size > raf.length()) damaged(format)
            val typeFlag = header[156].toInt().toChar()
            when (typeFlag) {
                'L' -> {
                    gnuLongName = readTarMetadata(raf, dataStart, size, format)
                        .toString(Charsets.UTF_8)
                        .trimEnd('\u0000')
                }
                'x' -> {
                    paxPath = parsePaxPath(readTarMetadata(raf, dataStart, size, format), format)
                }
                'g' -> Unit
                else -> {
                    val name = (paxPath ?: gnuLongName ?: headerName).trim()
                    if (name.isNotEmpty()) {
                        entries += TarEntry(
                            name = normalizeZipPath(name),
                            offset = dataStart,
                            size = size,
                            isDirectory = typeFlag == '5',
                        )
                    }
                    gnuLongName = null
                    paxPath = null
                }
            }
            val blocks = (size + 511) / 512
            position = dataStart + blocks * 512
        }
    }
    return entries
}

private fun readTarMetadata(raf: RandomAccessFile, offset: Long, size: Long, format: String): ByteArray {
    if (size > MAX_TAR_METADATA_BYTES) damaged(format)
    return try {
        raf.readFullyAt(offset, size.toInt())
    } catch (_: IOException) {
        damaged(format)
    }
}

/** Reads `path` out of a PAX extended header's length-prefixed UTF-8 records (T-111). */
private fun parsePaxPath(bytes: ByteArray, format: String): String? {
    var path: String? = null
    var index = 0
    while (index < bytes.size) {
        if (bytes[index] == 0.toByte()) break
        var space = index
        while (space < bytes.size && bytes[space] != ' '.code.toByte()) space++
        if (space >= bytes.size) damaged(format)
        val length = String(bytes, index, space - index, Charsets.US_ASCII).toIntOrNull()
            ?: damaged(format)
        if (length <= 0 || length > bytes.size - index) damaged(format)
        val recordEnd = index + length
        if (bytes[recordEnd - 1] != '\n'.code.toByte()) damaged(format)
        if (space + 1 > recordEnd - 1) damaged(format)
        val record = String(bytes, space + 1, recordEnd - 1 - (space + 1), Charsets.UTF_8)
        val equals = record.indexOf('=')
        if (equals > 0) {
            val key = record.substring(0, equals)
            if (key == "path") path = record.substring(equals + 1)
        }
        index = recordEnd
    }
    return path
}

private fun tarString(bytes: ByteArray, offset: Int, length: Int): String {
    var end = offset
    val limit = offset + length
    while (end < limit && bytes[end] != 0.toByte()) end++
    return String(bytes, offset, end - offset, Charsets.UTF_8)
}

fun isComicImagePath(path: String): Boolean {
    if (path.isEmpty()) return false
    val segments = path.split('/')
    if (segments.any { it.startsWith(".") || it.equals("__MACOSX", ignoreCase = true) }) return false
    return path.extensionLower() in IMAGE_EXTENSIONS
}
