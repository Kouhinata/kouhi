@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package io.github.kouhinata.kouhi.core.player.media3

import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import io.github.kouhinata.kouhi.core.player.decoder.DecoderMode
import io.github.kouhinata.kouhi.core.player.decoder.DecoderPolicy

/** The mode applies to video only: most phones have no hardware audio decoder at all. */
class KouhiCodecSelector(private val mode: DecoderMode) : MediaCodecSelector {
    override fun getDecoderInfos(
        mimeType: String,
        requiresSecureDecoder: Boolean,
        requiresTunnelingDecoder: Boolean,
    ): List<MediaCodecInfo> {
        val found = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
        if (!MimeTypes.isVideo(mimeType)) return found
        return DecoderPolicy.arrange(found, mode) { DecoderPolicy.isSoftware(it.name, it.softwareOnly) }
    }
}
