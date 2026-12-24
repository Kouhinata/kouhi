@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package io.github.kouhinata.kouhi.core.player.media3

import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.avi.AviExtractor
import io.github.kouhinata.kouhi.core.player.avi.AviTrack

/** Media3 picks an extractor by sniffing content, so renamed files still open. */
class KouhiExtractorsFactory(private val onDroppedTracks: (List<AviTrack>) -> Unit) : ExtractorsFactory {
    override fun createExtractors(): Array<Extractor> {
        val defaults = DefaultExtractorsFactory().createExtractors().filterNot { it.underlyingImplementation is AviExtractor }
        return (listOf<Extractor>(KouhiAviExtractor(onDroppedTracks)) + defaults).toTypedArray()
    }
}
