@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package io.github.kouhinata.kouhi.core.player.media3

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import io.github.kouhinata.kouhi.core.player.decoder.DecoderMode
import io.github.kouhinata.kouhi.core.player.decoder.FallbackPlanner
import io.github.kouhinata.kouhi.core.player.failure.CodecNames
import io.github.kouhinata.kouhi.core.player.failure.PlaybackFailure
import io.github.kouhinata.kouhi.core.player.failure.TrackKind

/**
 * Owns the ExoPlayer instance. Changing the decoder mode builds a new player that continues at
 * the same position and play state. Use from the main thread.
 */
class KouhiPlayback(private val context: Context, private val listener: Listener) {
    interface Listener {
        /** The watching layout must show this instance from now on. */
        fun onPlayer(player: ExoPlayer)
        fun onFailure(failure: PlaybackFailure)
    }

    var requestedMode = DecoderMode.AUTO
        private set
    private var runningMode = DecoderMode.AUTO
    private val planner = FallbackPlanner()
    private val main = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var fileName = ""

    fun open(item: MediaItem, fileName: String, startMs: Long = 0, playWhenReady: Boolean = true) {
        this.fileName = fileName
        planner.reset()
        start(requestedMode, listOf(item), 0, startMs, playWhenReady)
    }

    fun setMode(mode: DecoderMode) {
        requestedMode = mode
        planner.reset()
        restart(mode)
    }

    fun release() {
        player?.release()
        player = null
    }

    private fun restart(mode: DecoderMode) {
        val old = player ?: return
        val items = List(old.mediaItemCount) { old.getMediaItemAt(it) }
        start(mode, items, old.currentMediaItemIndex, old.currentPosition, old.playWhenReady)
    }

    private fun start(mode: DecoderMode, items: List<MediaItem>, index: Int, positionMs: Long, play: Boolean) {
        release()
        runningMode = mode
        val renderers = DefaultRenderersFactory(context)
            .setMediaCodecSelector(KouhiCodecSelector(mode))
            .setEnableDecoderFallback(true)
        val extractors = KouhiExtractorsFactory { dropped ->
            // Reported from the loading thread.
            main.post {
                dropped.forEach {
                    listener.onFailure(PlaybackFailure.NoDecoder(TrackKind.valueOf(it.type.name), it.codecName))
                }
            }
        }
        val sources = DefaultMediaSourceFactory(DefaultDataSource.Factory(context), extractors)
        val next = ExoPlayer.Builder(context, renderers).setMediaSourceFactory(sources).build()
        next.addListener(Events(next))
        next.setMediaItems(items, index, positionMs)
        next.playWhenReady = play
        next.prepare()
        player = next
        listener.onPlayer(next)
    }

    private inner class Events(private val owner: ExoPlayer) : Player.Listener {
        override fun onTracksChanged(tracks: Tracks) {
            for (type in listOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_TEXT)) {
                val groups = tracks.groups.filter { it.type == type }
                if (groups.isEmpty() || groups.any { it.isSupported }) continue
                val codec = CodecNames.of(groups.first().getTrackFormat(0).sampleMimeType)
                if (type == C.TRACK_TYPE_TEXT) {
                    listener.onFailure(PlaybackFailure.NoDecoder(TrackKind.SUBTITLE, codec))
                    continue
                }
                // Never a silent or black playback.
                owner.stop()
                listener.onFailure(
                    when {
                        type == C.TRACK_TYPE_AUDIO -> PlaybackFailure.NoDecoder(TrackKind.AUDIO, codec)
                        runningMode == DecoderMode.SOFTWARE -> PlaybackFailure.NoSoftwareDecoder(codec)
                        runningMode == DecoderMode.HARDWARE -> PlaybackFailure.NoHardwareDecoder(codec)
                        else -> PlaybackFailure.NoDecoder(TrackKind.VIDEO, codec)
                    },
                )
                return
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val exo = error as? ExoPlaybackException
            val format = exo?.takeIf { it.type == ExoPlaybackException.TYPE_RENDERER }?.rendererFormat
            if (format != null && error.errorCode in DECODER_ERRORS) {
                val video = format.sampleMimeType?.startsWith("video/") == true
                val fallback = if (video) planner.next(requestedMode, runningMode) else null
                if (fallback != null) {
                    // The player cannot be released from inside its own callback.
                    main.post { if (player === owner) restart(fallback) }
                    return
                }
                val decoder = (error.cause as? MediaCodecRenderer.DecoderInitializationException)?.codecInfo?.name
                listener.onFailure(
                    PlaybackFailure.DecoderFailed(
                        if (video) TrackKind.VIDEO else TrackKind.AUDIO,
                        CodecNames.of(format.sampleMimeType),
                        decoder,
                        error.errorCodeName,
                    ),
                )
                return
            }
            listener.onFailure(
                PlaybackFailure.BrokenFile(fileName, error.errorCodeName, error.cause?.message ?: error.message.orEmpty()),
            )
        }
    }

    private companion object {
        val DECODER_ERRORS = setOf(
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        )
    }
}
