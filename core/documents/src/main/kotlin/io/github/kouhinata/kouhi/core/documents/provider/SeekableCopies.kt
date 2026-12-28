package io.github.kouhinata.kouhi.core.documents.provider

import java.io.File
import java.util.Locale

/**
 * Archives and PDF need random access. A local file is used directly; a read-in-place location
 * (FR-002) is copied to one temporary file, and only the title used last keeps its copy.
 */
internal object SeekableCopies {
    private const val PREFIX = "kouhi-open-"
    private var owner: DocumentSource? = null
    private var copy: File? = null

    @Synchronized
    fun fileFor(source: DocumentSource, format: String): File {
        source.fileOrNull?.let { return it }
        copy?.takeIf { owner === source && it.isFile }?.let { return it }
        val target = File.createTempFile(PREFIX, ".${format.lowercase(Locale.ROOT)}")
        // Also removes copies left behind by an earlier run of the app.
        target.parentFile?.listFiles()
            ?.filter { it.name.startsWith(PREFIX) && it != target }
            ?.forEach { it.delete() }
        owner = null
        copy = null
        try {
            source.open().use { input -> target.outputStream().use { input.copyTo(it) } }
        } catch (error: Throwable) {
            target.delete()
            throw error
        }
        owner = source
        copy = target
        return target
    }
}
