package io.github.kouhinata.kouhi.core.documents.pdf

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import io.github.kouhinata.kouhi.core.model.ContentsEntry
import io.github.kouhinata.kouhi.core.model.DocumentPosition
import java.io.File
import java.io.IOException

/**
 * The platform has no outline API, so contents come from PdfBox on every Android version.
 * Blocking; call off the main thread. Each PDF page is one image block, so block equals page.
 */
class PdfOutline(private val context: Context, private val limits: TextLimits = TextLimits()) {
    fun read(file: File, password: String? = null): List<ContentsEntry> {
        if (file.length() > limits.maxBytes) return emptyList()
        return PdfBoxDocuments.load(context, file, password).use { document ->
            val root = document.documentCatalog.documentOutline ?: return@use emptyList()
            mutableListOf<ContentsEntry>().also { walk(document, root, 0, it, HashSet()) }
        }
    }

    private fun walk(document: PDDocument, node: PDOutlineNode, level: Int, into: MutableList<ContentsEntry>, seen: MutableSet<Any>) {
        var item: PDOutlineItem? = node.firstChild
        // Damaged files can link entries in a circle.
        while (item != null && level < MAX_DEPTH && into.size < MAX_ENTRIES && seen.add(item.cosObject)) {
            val page = try {
                item.findDestinationPage(document)?.let { document.pages.indexOf(it) }
            } catch (unsupported: IOException) {
                null
            }
            val title = item.title
            if (title != null && page != null && page >= 0) into += ContentsEntry(title, level, DocumentPosition(page))
            walk(document, item, level + 1, into, seen)
            item = item.nextSibling
        }
    }

    private companion object {
        const val MAX_DEPTH = 8
        const val MAX_ENTRIES = 5000
    }
}
