package io.github.kouhinata.kouhi.core.documents.provider

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DocumentFailureMessagesAndroidTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun check(failure: DocumentFailure, expected: String) {
        assertEquals(expected, failure.message(context))
        assertEquals(expected, failure.message(context.resources))
    }

    @Test fun everyFailureExplainsWhatHappened() {
        check(
            DocumentFailure.MissingFile,
            "This file could not be found. It may have been moved, deleted or is no longer available.",
        )
        check(DocumentFailure.PermissionDenied, "Kouhi does not have permission to read this file.")
        check(
            DocumentFailure.UnsupportedFormat(null),
            "This file has no extension, so Kouhi cannot tell what kind of file it is.",
        )
        check(DocumentFailure.UnsupportedFormat("zip"), "Kouhi does not support .zip files.")
        check(DocumentFailure.EmptyFile(), "This file is empty, so there is nothing to open.")
        check(DocumentFailure.EmptyFile("TXT"), "This TXT file is empty, so there is nothing to open.")
        check(DocumentFailure.Damaged("PDF"), "This PDF file is damaged or cannot be read.")
        check(
            DocumentFailure.Damaged("PDF", "bad xref"),
            "This PDF file is damaged or cannot be read (bad xref).",
        )
        check(DocumentFailure.DrmProtected("EPUB"), "This EPUB file is protected by DRM, so it cannot be opened.")
        check(
            DocumentFailure.PasswordRequired("PDF"),
            "This PDF file is locked. Enter its password to open it.",
        )
        check(DocumentFailure.WrongPassword("PDF"), "The password for this PDF file is wrong. Try again.")
        check(DocumentFailure.NotText("TXT"), "This TXT file contains binary data, not readable text.")
        check(DocumentFailure.TooLarge("TXT"), "This TXT file is too large to open safely.")
        check(DocumentFailure.OutOfMemory(), "There was not enough memory to open this file.")
        check(DocumentFailure.OutOfMemory("PDF"), "There was not enough memory to open this PDF file.")
        check(
            DocumentFailure.UnsupportedEncoding("TXT", "UTF-32"),
            "This TXT file uses UTF-32 text, and Kouhi cannot read that encoding.",
        )
        check(DocumentFailure.Unreadable(), "This file could not be read.")
        check(DocumentFailure.Unreadable("disk full"), "This file could not be read (disk full).")
    }

    @Test fun blankDetailsFallBackToPlainReasons() {
        check(
            DocumentFailure.UnsupportedFormat("  "),
            "This file has no extension, so Kouhi cannot tell what kind of file it is.",
        )
        check(DocumentFailure.EmptyFile(" "), "This file is empty, so there is nothing to open.")
        check(DocumentFailure.Damaged("PDF", "  "), "This PDF file is damaged or cannot be read.")
        check(DocumentFailure.OutOfMemory(""), "There was not enough memory to open this file.")
        check(DocumentFailure.Unreadable(" "), "This file could not be read.")
    }
}
