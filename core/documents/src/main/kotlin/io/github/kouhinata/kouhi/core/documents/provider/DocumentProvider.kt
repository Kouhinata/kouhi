package io.github.kouhinata.kouhi.core.documents.provider

import io.github.kouhinata.kouhi.core.model.Document

/** Turns one family of files into the one document model (FR-010, K-05, ARCHITECTURE). */
interface DocumentProvider {
    /** Format name used in error messages; uppercase, e.g. "TXT". */
    val format: String

    /** Lowercase extensions without the dot that this provider opens, e.g. setOf("txt"). */
    val extensions: Set<String>

    /**
     * Opens [source] into a [Document]. Blocking; call off the main thread.
     * Throws [DocumentProblemException] with a detailed reason when the file cannot be opened.
     */
    fun open(source: DocumentSource, password: String? = null): Document
}
