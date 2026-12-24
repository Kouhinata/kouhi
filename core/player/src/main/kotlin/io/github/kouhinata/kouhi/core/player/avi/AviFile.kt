package io.github.kouhinata.kouhi.core.player.avi

/** A sample ready to be handed to a decoder. */
data class AviSample(val track: AviTrack, val timeUs: Long, val keyFrame: Boolean, val position: Long, val size: Int)

/** Where to continue reading, and the sample count of each track at that point. */
data class AviCursor(val position: Long, val timeUs: Long, val units: Map<Int, Long>)

/** A parsed file: tracks, media segments and the seek index. */
class AviFile internal constructor(
    val tracks: List<AviTrack>,
    private val segments: List<LongRange>,
    private val index: Map<Int, List<AviChunkRef>>,
    val seeking: AviSeeking,
) {
    /** Tracks that are left out because Android has no name for their codec. */
    val droppedTracks: List<AviTrack> = tracks.filter { it.mimeType == null }
    val playableTracks: List<AviTrack> = tracks.filter { it.mimeType != null }

    /** For each track, the number of timing units before each indexed chunk, plus the total. */
    private val unitsBefore: Map<Int, LongArray> = playableTracks.associate { track ->
        val chunks = index[track.number].orEmpty()
        val sums = LongArray(chunks.size + 1)
        chunks.forEachIndexed { i, chunk -> sums[i + 1] = sums[i] + units(track, chunk.size) }
        track.number to sums
    }

    val durationUs: Long = playableTracks.maxOfOrNull { timeOf(it, unitsBefore.getValue(it.number).last()) } ?: 0L

    val start = AviCursor(segments.first().first, 0, emptyMap())

    /**
     * How far a chunk moves its track's clock: bytes for constant-bitrate audio, decoder frames
     * for variable-bitrate audio, one frame for video. An empty video chunk repeats the last frame.
     */
    fun units(track: AviTrack, size: Int): Long = when {
        track.type == AviTrackType.VIDEO -> 1
        track.sampleSize > 0 -> size.toLong()
        track.blockAlign > 0 -> ((size.toLong() + track.blockAlign - 1) / track.blockAlign)
        else -> 1
    }

    fun timeOf(track: AviTrack, units: Long): Long {
        val count = if (track.type == AviTrackType.AUDIO && track.sampleSize > 0) {
            units.toDouble() / track.sampleSize
        } else {
            units.toDouble()
        }
        return (count * track.scale * 1_000_000 / track.rate).toLong()
    }

    /** Starts at the video key frame at or before [timeUs] and lines the other tracks up with it. */
    fun seek(timeUs: Long): AviCursor {
        val lead = playableTracks.firstOrNull { it.type == AviTrackType.VIDEO && index[it.number]?.isNotEmpty() == true }
            ?: playableTracks.firstOrNull { index[it.number]?.isNotEmpty() == true }
            ?: return start
        val chunks = index.getValue(lead.number)
        val sums = unitsBefore.getValue(lead.number)
        var found = 0
        for (i in chunks.indices) {
            if (timeOf(lead, sums[i]) > timeUs) break
            if (chunks[i].keyFrame) found = i
        }
        val position = chunks[found].position
        val units = playableTracks.associate { track ->
            val list = index[track.number].orEmpty()
            var low = 0
            var high = list.size
            while (low < high) {
                val mid = (low + high) ushr 1
                if (list[mid].position < position) low = mid + 1 else high = mid
            }
            track.number to unitsBefore.getValue(track.number)[low]
        }
        return AviCursor(position, timeOf(lead, sums[found]), units)
    }

    fun reader(source: ByteSource, from: AviCursor = start) = SampleReader(source, from)

    /** Walks the media segments in file order. */
    inner class SampleReader internal constructor(private val source: ByteSource, from: AviCursor) {
        private var position = from.position
        private val units = from.units.toMutableMap()
        private val byNumber = playableTracks.associateBy { it.number }
        private val keyPositions: Map<Int, Set<Long>> = index.mapValues { (_, chunks) ->
            chunks.filter { it.keyFrame }.mapTo(HashSet()) { it.position }
        }

        /** Null at the end of the media, including a file that was cut off. */
        fun next(): AviSample? {
            while (true) {
                val segment = segments.firstOrNull { position <= it.last } ?: return null
                if (position < segment.first) position = segment.first
                val head = ByteArray(8)
                if (!source.readFully(position, head)) return null
                val id = head.text(0)
                val size = head.u32(4)
                if (id == "LIST") {
                    position += 12
                    continue
                }
                if (size > AviParser.MAX_SAMPLE) {
                    // Damaged data: skip to the next indexed chunk instead of giving up.
                    position = index.values.mapNotNull { list -> list.firstOrNull { it.position > position }?.position }
                        .minOrNull() ?: return null
                    continue
                }
                val at = position
                position += 8 + size + (size and 1)
                val track = AviParser.streamNumber(id)?.let { byNumber[it] } ?: continue
                if (source.length >= 0 && at + 8 + size > source.length) return null
                val before = units[track.number] ?: 0
                units[track.number] = before + units(track, size.toInt())
                if (size == 0L) continue
                val keys = keyPositions[track.number]
                val key = when {
                    track.type == AviTrackType.AUDIO -> true
                    keys != null -> at in keys
                    else -> isKey(track, at + 8, size.toInt())
                }
                return AviSample(track, timeOf(track, before), key, at + 8, size.toInt())
            }
        }

        private fun isKey(track: AviTrack, payload: Long, size: Int): Boolean {
            val data = ByteArray(minOf(size, 256))
            return source.readFully(payload, data) && AviFourCc.isKeyFrame(track.mimeType, data)
        }
    }
}
