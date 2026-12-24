package io.github.kouhinata.kouhi.core.player.failure

import android.content.Context
import io.github.kouhinata.kouhi.core.player.R

fun PlaybackFailure.message(context: Context): String {
    fun kind(kind: TrackKind) = context.getString(
        when (kind) {
            TrackKind.VIDEO -> R.string.player_track_video
            TrackKind.AUDIO -> R.string.player_track_audio
            TrackKind.SUBTITLE -> R.string.player_track_subtitle
        },
    )
    return when (this) {
        is PlaybackFailure.UnsupportedContainer -> context.getString(R.string.player_unsupported_container, fileName, detected)
        is PlaybackFailure.UnknownContainer -> context.getString(R.string.player_unknown_container, fileName)
        is PlaybackFailure.NoDecoder -> context.getString(R.string.player_no_decoder, kind(kind), codec)
        is PlaybackFailure.DecoderFailed -> context.getString(
            R.string.player_decoder_failed, kind(kind), codec,
            decoder ?: context.getString(R.string.player_unknown_decoder), detail,
        )
        is PlaybackFailure.NoSoftwareDecoder -> context.getString(R.string.player_no_software, codec)
        is PlaybackFailure.NoHardwareDecoder -> context.getString(R.string.player_no_hardware, codec)
        is PlaybackFailure.BrokenFile -> context.getString(R.string.player_broken_file, fileName, detected, detail)
    }
}
