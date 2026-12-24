package io.github.kouhinata.kouhi.core.documents.importing

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class FileFingerprintTest {
    @Test fun sha256MatchesKnownVectors() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256Hex(ByteArrayInputStream(ByteArray(0))),
        )
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            sha256Hex(ByteArrayInputStream("hello".toByteArray())),
        )
    }

    @Test fun fingerprintCountsSizeAndHashesSameBytes() {
        val bytes = ByteArray(70_000) { (it % 251).toByte() }
        val first = fingerprintStream(ByteArrayInputStream(bytes))
        val second = fingerprintStream(ByteArrayInputStream(bytes.copyOf()))

        assertEquals(70_000L, first.size)
        assertEquals(first, second)
        assertEquals(sha256Hex(ByteArrayInputStream(bytes)), first.sha256)
    }

    @Test fun oneChangedByteChangesTheFingerprint() {
        val original = ByteArray(32) { it.toByte() }
        val changed = original.copyOf().also { it[5] = (it[5] + 1).toByte() }

        val a = fingerprintStream(ByteArrayInputStream(original))
        val b = fingerprintStream(ByteArrayInputStream(changed))

        assertEquals(a.size, b.size)
        assertEquals(false, a.sha256 == b.sha256)
    }
}
