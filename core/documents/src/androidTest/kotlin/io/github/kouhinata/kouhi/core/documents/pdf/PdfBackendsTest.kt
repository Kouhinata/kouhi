package io.github.kouhinata.kouhi.core.documents.pdf

import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import io.github.kouhinata.kouhi.core.documents.provider.DocumentProviders
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Run on API 26, 34 and 35 so that both text paths are compared on the same files. */
@RunWith(AndroidJUnit4::class)
class PdfBackendsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun pdf(name: String, text: String?): File {
        val file = File(context.cacheDir, name)
        val document = PdfDocument()
        val page = document.startPage(PdfDocument.PageInfo.Builder(300, 400, 1).create())
        if (text != null) page.canvas.drawText(text, 30f, 60f, Paint().apply { textSize = 18f })
        document.finishPage(page)
        file.outputStream().use(document::writeTo)
        document.close()
        return file
    }

    private fun protect(source: File, password: String): File {
        val target = File(context.cacheDir, "locked.pdf")
        PDDocument.load(source).use {
            it.protect(StandardProtectionPolicy("owner-secret", password, AccessPermission()).apply { encryptionKeyLength = 128 })
            it.save(target)
        }
        return target
    }

    private fun backends(file: File) = listOfNotNull(
        PdfBoxTextBackend(context, file),
        if (Build.VERSION.SDK_INT >= 35) PlatformPdfTextBackend(file) else null,
    )

    @Test fun textAndPositionHaveTheSameShape() {
        for (backend in backends(pdf("text.pdf", "Kouhi reads"))) {
            backend.open(null).use {
                val page = it.readPage(0)
                assertTrue(page.text.contains("Kouhi reads"))
                val rect = page.rectsFor(0, 5).first()
                assertTrue(rect.left in 0.05f..0.15f)
                assertTrue(rect.top in 0.05f..0.2f)
            }
        }
    }

    /** Stored row by row, so only the reading order keeps each column together. */
    @Test fun columnsAreReadOneAfterTheOther() {
        val file = File(context.cacheDir, "columns.pdf")
        val document = PdfDocument()
        val page = document.startPage(PdfDocument.PageInfo.Builder(300, 400, 1).create())
        val paint = Paint().apply { textSize = 9f }
        for (row in 0..5) {
            page.canvas.drawText("left column line $row text", 20f, 60f + row * 18, paint)
            page.canvas.drawText("right column line $row text", 165f, 60f + row * 18, paint)
        }
        document.finishPage(page)
        file.outputStream().use(document::writeTo)
        document.close()
        for (backend in backends(file)) {
            backend.open(null).use {
                val text = it.readPage(0).text
                assertTrue(text, text.indexOf("left column line 5") < text.indexOf("right column line 0"))
            }
        }
    }

    @Test fun providerOpensPagesAsImageBlocks() {
        val opened = DocumentProviders.open(context, pdf("open.pdf", "Kouhi reads").absolutePath)
        assertEquals(1, opened.blocks.size)
        val png = opened.content.renderPage(0, 300)
        val picture = BitmapFactory.decodeByteArray(png, 0, png.size)
        assertEquals(300 to 400, picture.width to picture.height)
    }

    @Test fun passwordWorksOnEveryPath() {
        val file = protect(pdf("plain.pdf", "secret words"), "open-me")
        for (backend in backends(file)) {
            assertEquals(PdfProblem.PASSWORD_REQUIRED, assertThrows(PdfOpenException::class.java) { backend.open(null) }.problem)
            assertEquals(PdfProblem.WRONG_PASSWORD, assertThrows(PdfOpenException::class.java) { backend.open("no") }.problem)
            backend.open("open-me").use { assertTrue(it.readPage(0).text.contains("secret words")) }
        }
        PdfPages.open(context, file, "open-me").use { assertEquals(300, it.render(0, 300).width) }
    }

    @Test fun pageWithoutTextIsStillDrawn() {
        val file = pdf("scan.pdf", null)
        for (backend in backends(file)) backend.open(null).use { assertEquals("", it.readPage(0).text) }
        PdfPages.open(context, file).use { assertEquals(400, it.render(0, 300).height) }
    }
}
