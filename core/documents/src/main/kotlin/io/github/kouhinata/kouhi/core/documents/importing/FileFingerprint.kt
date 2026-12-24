package io.github.kouhinata.kouhi.core.documents.importing

import java.io.InputStream
import java.security.MessageDigest

/** Exact identity of a file's bytes: its length and SHA-256 hex digest. */
data class StreamFingerprint(
    val size: Long,
    val sha256: String,
)

/** Reads the whole stream once and returns its size and SHA-256 hex digest. */
fun fingerprintStream(input: InputStream): StreamFingerprint {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        digest.update(buffer, 0, read)
    }
    return StreamFingerprint(total, digest.digest().toHex())
}

/** SHA-256 hex digest of a stream; used to match a picked file with one already imported. */
fun sha256Hex(input: InputStream): String = fingerprintStream(input).sha256

private fun ByteArray.toHex(): String {
    val digits = "0123456789abcdef"
    val out = StringBuilder(size * 2)
    for (byte in this) {
        val value = byte.toInt() and 0xff
        out.append(digits[value ushr 4])
        out.append(digits[value and 0x0f])
    }
    return out.toString()
}
