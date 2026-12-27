package io.github.kouhinata.kouhi.core.model

import java.io.IOException
import java.io.InputStream

/**
 * Lazy access to the stored bytes behind document blocks: images, audio, video and rendered pages.
 * Blocking calls; the reading layout calls them off the main thread.
 */
interface DocumentContent {
    /** Opens resource [id] fresh; throws [IOException] with a plain reason when it is missing or unreadable. */
    @Throws(IOException::class)
    fun openResource(id: String): InputStream

    /** Renders page [page] as encoded image bytes (PNG or JPEG) about [widthPx] wide; PDF, G5. */
    @Throws(IOException::class)
    fun renderPage(page: Int, widthPx: Int): ByteArray {
        throw IOException("Page images are not available in this document")
    }

    /** A document with no stored resources, such as plain text. */
    object None : DocumentContent {
        override fun openResource(id: String): InputStream =
            throw IOException("This document has no stored resources")
    }
}
