package io.github.kouhinata.kouhi.core.documents.importing

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Proves Android's ZipFile fallback reads legacy non-UTF-8 names (T-111 F-02). */
@RunWith(AndroidJUnit4::class)
class ZipCharsetAndroidTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun shiftJisEntryNamesOpenAndGiveTheCover() {
        val file = File(context.cacheDir, "shift-jis-${System.nanoTime()}.cbz")
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)
        try {
            ZipOutputStream(file.outputStream(), Charset.forName("Shift_JIS")).use { zip ->
                zip.putNextEntry(ZipEntry("第1話.jpg"))
                zip.write(jpeg)
                zip.closeEntry()
            }

            val metadata = FormatInspector.inspect(file, "manga.cbz")

            assertEquals("image/jpeg", metadata.coverMime)
            assertArrayEquals(jpeg, metadata.coverBytes)
        } finally {
            file.delete()
        }
    }
}
