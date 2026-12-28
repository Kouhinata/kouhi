package io.github.kouhinata.kouhi.feature.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.kouhinata.kouhi.core.design.KouhiText
import io.github.kouhinata.kouhi.core.design.KouhiType
import io.github.kouhinata.kouhi.core.model.DocumentContent
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed interface PageImage {
    data object Loading : PageImage
    data class Ready(val slices: List<ImageBitmap>) : PageImage
    data class Failed(@StringRes val reason: Int) : PageImage
}

/**
 * One stored picture at the full width of the reading paper (FR-010, K-05, T-204).
 * A page-shaped space is held while it loads, so pages further down are not read early.
 */
@Composable
internal fun ReaderPageImage(
    content: DocumentContent,
    resourceId: String,
    altText: String?,
    color: Color,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        val targetWidth = constraints.maxWidth
        val page by produceState<PageImage>(PageImage.Loading, content, resourceId, targetWidth) {
            value = withContext(Dispatchers.IO) { loadPage(content, resourceId, targetWidth) }
        }
        val label = altText?.takeIf { it.isNotBlank() } ?: resourceId.substringAfterLast('/')
        when (val current = page) {
            PageImage.Loading -> Box(
                modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                contentAlignment = Alignment.Center,
            ) {
                KouhiText(
                    text = stringResource(R.string.reader_image_loading),
                    style = KouhiType.captionItalic,
                    color = color,
                )
            }
            is PageImage.Ready -> Column(
                modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = label },
                verticalArrangement = Arrangement.Top,
            ) {
                current.slices.forEach { slice ->
                    Image(
                        bitmap = slice,
                        contentDescription = null,
                        modifier = Modifier.fillMaxWidth().aspectRatio(slice.width.toFloat() / slice.height),
                        contentScale = ContentScale.FillBounds,
                    )
                }
            }
            is PageImage.Failed -> KouhiText(
                text = stringResource(
                    R.string.reader_image_failed,
                    label,
                    stringResource(current.reason),
                ),
                style = KouhiType.captionItalic,
                color = color,
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Blocking read and decode; the technical detail goes to the log, the screen gets a plain reason. */
private fun loadPage(content: DocumentContent, resourceId: String, targetWidth: Int): PageImage = try {
    val bytes = content.openResource(resourceId).use { it.readBytes() }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val options = BitmapFactory.Options().apply {
        inSampleSize = pageSampleSize(bounds.outWidth, bounds.outHeight, targetWidth)
    }
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    if (bitmap == null) {
        PageImage.Failed(R.string.reader_image_unsupported)
    } else {
        PageImage.Ready(
            pageSlices(bitmap.height).map { (top, height) ->
                Bitmap.createBitmap(bitmap, 0, top, bitmap.width, height).asImageBitmap()
            },
        )
    }
} catch (error: SecurityException) {
    Log.w("KouhiReader", "No permission to read page $resourceId", error)
    PageImage.Failed(R.string.reader_image_no_permission)
} catch (error: IOException) {
    Log.w("KouhiReader", "Could not read page $resourceId", error)
    PageImage.Failed(
        when {
            error.cause is SecurityException -> R.string.reader_image_no_permission
            error is FileNotFoundException -> R.string.reader_image_missing
            else -> R.string.reader_image_unreadable
        },
    )
} catch (_: OutOfMemoryError) {
    PageImage.Failed(R.string.reader_image_memory)
}
