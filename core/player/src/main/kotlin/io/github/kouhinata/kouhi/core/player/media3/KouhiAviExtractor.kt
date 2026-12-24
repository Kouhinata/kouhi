@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package io.github.kouhinata.kouhi.core.player.media3

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.ParserException
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.extractor.AacUtil
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import io.github.kouhinata.kouhi.core.player.avi.AviDemuxer
import io.github.kouhinata.kouhi.core.player.avi.AviException
import io.github.kouhinata.kouhi.core.player.avi.AviFile
import io.github.kouhinata.kouhi.core.player.avi.AviSample
import io.github.kouhinata.kouhi.core.player.avi.AviSeeking
import io.github.kouhinata.kouhi.core.player.avi.AviTrack
import io.github.kouhinata.kouhi.core.player.avi.AviTrackType
import io.github.kouhinata.kouhi.core.player.avi.ForwardInput
import java.io.EOFException

/** Kouhi's AVI extractor, used instead of Media3's (OpenDML, files above 2 GB, bad indexes). */
class KouhiAviExtractor(private val onDroppedTracks: (List<AviTrack>) -> Unit) : Extractor, AviDemuxer.Output {
    private val demuxer = AviDemuxer(this)
    private val tracks = mutableMapOf<Int, TrackOutput>()
    private lateinit var output: ExtractorOutput

    override fun sniff(input: ExtractorInput): Boolean {
        val head = ByteArray(12)
        if (!input.peekFully(head, 0, head.size, true)) return false
        return String(head, 0, 4, Charsets.ISO_8859_1) == "RIFF" && String(head, 8, 4, Charsets.ISO_8859_1) == "AVI "
    }

    override fun init(output: ExtractorOutput) {
        this.output = output
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val step = try {
            demuxer.step(Forward(input))
        } catch (error: AviException) {
            throw ParserException.createForMalformedContainer(error.message, error)
        }
        return when (step) {
            AviDemuxer.Step.Continue -> Extractor.RESULT_CONTINUE
            AviDemuxer.Step.End -> Extractor.RESULT_END_OF_INPUT
            is AviDemuxer.Step.SeekTo -> {
                seekPosition.position = step.position
                Extractor.RESULT_SEEK
            }
        }
    }

    override fun onFile(file: AviFile) {
        for (track in file.playableTracks) {
            val type = if (track.type == AviTrackType.VIDEO) C.TRACK_TYPE_VIDEO else C.TRACK_TYPE_AUDIO
            val target = output.track(track.number, type)
            target.format(format(track))
            target.durationUs(file.durationUs)
            tracks[track.number] = target
        }
        output.endTracks()
        output.seekMap(
            if (file.seeking == AviSeeking.NOT_SEEKABLE) SeekMap.Unseekable(file.durationUs) else AviSeekMap(file),
        )
        if (file.droppedTracks.isNotEmpty()) onDroppedTracks(file.droppedTracks)
    }

    override fun onSample(sample: AviSample, data: ByteArray) {
        val target = tracks.getValue(sample.track.number)
        target.sampleData(ParsableByteArray(data), data.size)
        target.sampleMetadata(sample.timeUs, if (sample.keyFrame) C.BUFFER_FLAG_KEY_FRAME else 0, data.size, 0, null)
    }

    override fun seek(position: Long, timeUs: Long) = demuxer.seek(position, timeUs)

    override fun release() = Unit

    private fun format(track: AviTrack): Format {
        val mime = checkNotNull(track.mimeType)
        val builder = Format.Builder().setId(track.number).setSampleMimeType(mime).setLabel(track.name)
        if (track.type == AviTrackType.VIDEO) {
            builder.setWidth(track.width).setHeight(track.height)
            if (mime == "video/mp4v-es" && track.codecData.isNotEmpty()) builder.setInitializationData(listOf(track.codecData))
        } else {
            builder.setChannelCount(track.channels).setSampleRate(track.sampleRate)
            if (mime == "audio/raw") builder.setPcmEncoding(Util.getPcmEncoding(track.bitsPerSample))
            if (mime == "audio/mp4a-latm") {
                val config = track.codecData.takeIf { it.isNotEmpty() }
                    ?: AacUtil.buildAacLcAudioSpecificConfig(track.sampleRate, track.channels)
                builder.setInitializationData(listOf(config))
            }
        }
        return builder.build()
    }

    private class Forward(private val input: ExtractorInput) : ForwardInput {
        override val position get() = input.position
        override val length get() = input.length
        override fun skip(count: Long) {
            var left = count
            while (left > 0) {
                val part = minOf(left, Int.MAX_VALUE.toLong()).toInt()
                input.skipFully(part)
                left -= part
            }
        }

        override fun read(dest: ByteArray, offset: Int, count: Int): Boolean = try {
            input.readFully(dest, offset, count, true)
        } catch (truncated: EOFException) {
            false
        }
    }

    private class AviSeekMap(private val file: AviFile) : SeekMap {
        override fun isSeekable() = true
        override fun getDurationUs() = file.durationUs
        override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
            val cursor = file.seek(timeUs)
            return SeekMap.SeekPoints(SeekPoint(cursor.timeUs, cursor.position))
        }
    }
}
