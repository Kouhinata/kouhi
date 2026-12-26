package io.github.kouhinata.kouhi.core.documents.importing

import java.io.ByteArrayOutputStream
import java.io.File

/** Folder under the app's files directory where Kouhi keeps its own imported copies. */
const val IMPORTS_DIR = "imports"

/**
 * The file at [location] when it is inside [ownedDirectory], otherwise null (FR-001, FR-002, FR-006).
 * Only absolute paths outside URIs qualify; both sides are canonicalized first so parent-folder
 * escapes and symlinks never count as Kouhi-owned.
 */
fun ownedKouhiFile(location: String?, ownedDirectory: File): File? {
    if (location.isNullOrBlank() || location.contains("://")) return null
    val raw = File(location)
    if (!raw.isAbsolute) return null
    val dir = try {
        ownedDirectory.canonicalFile
    } catch (_: Exception) {
        return null
    }
    val file = try {
        raw.canonicalFile
    } catch (_: Exception) {
        return null
    }
    if (file == dir || !file.path.startsWith(dir.path + File.separator)) return null
    return file
}

/** Decodes percent-encoded UTF-8 document ids once; malformed `%` stays as written. */
fun percentDecode(value: String): String {
    if ('%' !in value) return value
    val out = StringBuilder(value.length)
    val bytes = ByteArrayOutputStream()
    fun flushBytes() {
        if (bytes.size() > 0) {
            out.append(bytes.toByteArray().toString(Charsets.UTF_8))
            bytes.reset()
        }
    }
    var index = 0
    while (index < value.length) {
        val ch = value[index]
        if (ch == '%' && index + 2 < value.length) {
            val hi = Character.digit(value[index + 1], 16)
            val lo = Character.digit(value[index + 2], 16)
            if (hi >= 0 && lo >= 0) {
                bytes.write((hi shl 4) or lo)
                index += 3
                continue
            }
        }
        flushBytes()
        out.append(ch)
        index++
    }
    flushBytes()
    return out.toString()
}
