@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package io.github.kouhinata.kouhi.core.player.media3

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import io.github.kouhinata.kouhi.core.player.container.Container
import io.github.kouhinata.kouhi.core.player.container.ContainerSniffer
import io.github.kouhinata.kouhi.core.player.failure.PlaybackFailure
import java.io.IOException

/** Looks at the first bytes before playback, so that a hopeless file gets a clear reason. */
class MediaProbe(private val factory: DataSource.Factory) {
    /** Blocking; call off the main thread. */
    fun detect(uri: Uri): Container {
        val source = factory.createDataSource()
        try {
            source.open(DataSpec(uri))
            val head = ByteArray(ContainerSniffer.SNIFF_BYTES)
            var filled = 0
            while (filled < head.size) {
                val read = source.read(head, filled, head.size - filled)
                if (read == C.RESULT_END_OF_INPUT) break
                filled += read
            }
            return ContainerSniffer.sniff(head.copyOf(filled))
        } finally {
            source.close()
        }
    }

    /** Null when the file is worth handing to the player. */
    fun check(uri: Uri, fileName: String): PlaybackFailure? {
        val container = try {
            detect(uri)
        } catch (error: IOException) {
            return PlaybackFailure.BrokenFile(fileName, Container.UNKNOWN.label, error.message ?: error.javaClass.simpleName)
        }
        return when {
            container == Container.UNKNOWN -> PlaybackFailure.UnknownContainer(fileName)
            !container.playable -> PlaybackFailure.UnsupportedContainer(fileName, container.label)
            else -> null
        }
    }
}
