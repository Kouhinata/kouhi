package io.github.kouhinata.kouhi.core.player.avi

/**
 * Reads AVI headers and indexes. All sizes and offsets are read as unsigned 32-bit or 64-bit
 * values, so files above 2 GB work. OpenDML files (several RIFF segments) are followed to the end.
 */
class AviParser(private val source: ByteSource, private val scanLimit: Long = DEFAULT_SCAN_LIMIT) {

    fun parse(): AviFile {
        val header = bytes(0, 12) ?: throw AviException("The file is too short to be an AVI file")
        if (header.text(0) != "RIFF" || header.text(8) != "AVI ") throw AviException("The AVI header is missing")

        var streams: List<Stream> = emptyList()
        var movi: LongRange? = null
        var legacyIndex: Pair<Long, Long>? = null
        val riffEnd = 8 + header.u32(4)
        var position = 12L
        while (position + 8 <= limit(riffEnd)) {
            val chunk = bytes(position, 8) ?: break
            val id = chunk.text(0)
            val size = chunk.u32(4)
            if (id == "LIST") {
                when (bytes(position + 8, 4)?.text(0)) {
                    "hdrl" -> streams = parseHeaderList(position + 12, size - 4)
                    // A recording that was cut off often leaves the movi size at zero.
                    "movi" -> movi = position + 12 until if (size <= 4) limit(Long.MAX_VALUE) else position + 8 + size
                }
            } else if (id == "idx1") {
                legacyIndex = position + 8 to size
            }
            position += 8 + size + (size and 1)
        }
        if (streams.isEmpty()) throw AviException("The AVI file describes no streams")
        val firstMovi = movi ?: throw AviException("The AVI file has no media data")

        val tracks = streams.mapNotNull { it.track }
        if (tracks.none { it.mimeType != null }) {
            val names = tracks.joinToString { it.codecName }.ifEmpty { "none" }
            throw AviException("No playable stream in this AVI file (found: $names)")
        }
        val segments = segments(firstMovi, riffEnd)
        val playable = tracks.filter { it.mimeType != null }

        openDmlIndex(streams, playable)?.let { return AviFile(tracks, segments, it, AviSeeking.OPENDML_INDEX) }
        // idx1 only describes the first segment, so it is not enough for a multi-segment file.
        if (segments.size == 1) {
            legacyIndex?.let { (at, size) -> legacyIndex(at, size, firstMovi, playable) }
                ?.let { return AviFile(tracks, segments, it, AviSeeking.LEGACY_INDEX) }
        }
        if (source.length in 0..scanLimit) {
            return AviFile(tracks, segments, scan(segments, playable), AviSeeking.SCANNED)
        }
        return AviFile(tracks, segments, emptyMap(), AviSeeking.NOT_SEEKABLE)
    }

    private class Stream(val track: AviTrack?, val indexPosition: Long?)

    private fun parseHeaderList(start: Long, size: Long): List<Stream> {
        if (size <= 0 || size > MAX_HEADER) throw AviException("The AVI header has an impossible size")
        val streams = mutableListOf<Stream>()
        forEachChunk(start, start + size) { id, at, length ->
            if (id == "LIST" && bytes(at, 4)?.text(0) == "strl") {
                streams += parseStream(streams.size, at + 4, at + length)
            }
        }
        return streams
    }

    private fun parseStream(number: Int, start: Long, end: Long): Stream {
        var strh: ByteArray? = null
        var strf: ByteArray? = null
        var name: String? = null
        var indexPosition: Long? = null
        forEachChunk(start, end) { id, at, length ->
            if (length > MAX_HEADER) return@forEachChunk
            when (id) {
                "strh" -> strh = bytes(at, length.toInt())
                "strf" -> strf = bytes(at, length.toInt())
                "strn" -> name = bytes(at, length.toInt())?.decodeToString()?.trimEnd('\u0000')
                "indx" -> indexPosition = at - 8
            }
        }
        val header = strh?.takeIf { it.size >= 48 }
        val format = strf
        if (header == null || format == null) return Stream(null, null)
        val scale = header.u32(20).coerceAtLeast(1)
        val rate = header.u32(24).coerceAtLeast(1)
        val sampleSize = header.u32(44).toInt()
        val track = when (header.text(0)) {
            "vids" -> format.takeIf { it.size >= 20 }?.let {
                val code = it.text(16)
                AviTrack(
                    number, AviTrackType.VIDEO, AviFourCc.videoMime(code), AviFourCc.videoName(code),
                    scale, rate, sampleSize, 0, width = it.u32(4).toInt(),
                    height = kotlin.math.abs(it.u32(8).toInt()),
                    codecData = if (it.size > 40) it.copyOfRange(40, it.size) else ByteArray(0), name = name,
                )
            }
            "auds" -> format.takeIf { it.size >= 14 }?.let {
                val tag = it.u16(0)
                val extra = if (it.size >= 18) minOf(it.u16(16), it.size - 18) else 0
                AviTrack(
                    number, AviTrackType.AUDIO, AviFourCc.audioMime(tag), AviFourCc.audioName(tag),
                    scale, rate, sampleSize, it.u16(12), channels = it.u16(2), sampleRate = it.u32(4).toInt(),
                    bitsPerSample = if (it.size >= 16) it.u16(14) else 0,
                    codecData = if (extra > 0) it.copyOfRange(18, 18 + extra) else ByteArray(0), name = name,
                )
            }
            else -> null
        }
        return Stream(track, indexPosition)
    }

    /** The first movi list plus the movi list of every following RIFF AVIX segment. */
    private fun segments(first: LongRange, firstRiffEnd: Long): List<LongRange> {
        val segments = mutableListOf(first)
        var position = firstRiffEnd + (firstRiffEnd and 1)
        while (true) {
            val riff = bytes(position, 24) ?: break
            if (riff.text(0) != "RIFF" || riff.text(8) != "AVIX" || riff.text(20) != "movi") break
            val moviSize = riff.u32(16)
            segments += position + 24 until position + 20 + moviSize
            val size = riff.u32(4)
            position += 8 + size + (size and 1)
        }
        return segments
    }

    /** Super index in each stream header pointing at standard indexes anywhere in the file. */
    private fun openDmlIndex(streams: List<Stream>, playable: List<AviTrack>): Map<Int, List<AviChunkRef>>? {
        val result = mutableMapOf<Int, List<AviChunkRef>>()
        for (track in playable) {
            val at = streams[track.number].indexPosition ?: return null
            val head = bytes(at, 32) ?: return null
            // Index type 0 is an index of indexes.
            if ((head[11].toInt() and 0xFF) != 0) return null
            val entries = head.u32(12)
            if (entries <= 0 || entries > MAX_SUPER_ENTRIES) return null
            val table = bytes(at + 32, (entries * 16).toInt()) ?: return null
            val chunks = mutableListOf<AviChunkRef>()
            for (i in 0 until entries.toInt()) {
                if (!standardIndex(table.u64(i * 16), chunks)) return null
            }
            if (chunks.isEmpty()) return null
            result[track.number] = chunks
        }
        return result
    }

    private fun standardIndex(at: Long, into: MutableList<AviChunkRef>): Boolean {
        val head = bytes(at, 32) ?: return false
        if (head.u16(8) != 2 || head[11].toInt() != 1) return false
        val entries = head.u32(12)
        if (entries < 0 || entries > MAX_ENTRIES) return false
        val base = head.u64(20)
        val table = bytes(at + 32, (entries * 8).toInt()) ?: return false
        for (i in 0 until entries.toInt()) {
            // Offsets point at the payload; bit 31 of the size marks a frame that is not a key frame.
            val payload = base + table.u32(i * 8)
            val raw = table.u32(i * 8 + 4)
            into += AviChunkRef(payload - 8, (raw and 0x7FFFFFFF).toInt(), raw and 0x80000000L == 0L)
        }
        return true
    }

    /** Returns null when the index does not match the file, so that the file is scanned instead. */
    private fun legacyIndex(at: Long, size: Long, movi: LongRange, playable: List<AviTrack>): Map<Int, List<AviChunkRef>>? {
        val count = minOf(size / 16, MAX_ENTRIES)
        if (count == 0L) return null
        val table = bytes(at, (count * 16).toInt()) ?: return null
        val result = playable.associate { it.number to mutableListOf<AviChunkRef>() }
        var base: Long? = null
        for (i in 0 until count.toInt()) {
            val id = table.text(i * 16)
            val list = result[streamNumber(id) ?: continue] ?: continue
            val offset = table.u32(i * 16 + 8)
            // The offset counts from the movi fourCC in most files and from the file start in others.
            val shift = base ?: listOf(movi.first - 4, 0L).firstOrNull { bytes(it + offset, 4)?.text(0) == id }
                ?: return null
            base = shift
            val position = shift + offset
            if (position !in movi) return null
            list += AviChunkRef(position, table.u32(i * 16 + 12).toInt(), table.u32(i * 16 + 4) and 0x10L != 0L)
        }
        if (result.values.any { it.isEmpty() }) return null
        val last = result.values.map { it.last() }.maxBy { it.position }
        val valid = bytes(last.position, 4)?.text(0)?.let(::streamNumber) != null
        return result.takeIf { valid }
    }

    private fun scan(segments: List<LongRange>, playable: List<AviTrack>): Map<Int, List<AviChunkRef>> {
        val result = playable.associate { it.number to mutableListOf<AviChunkRef>() }
        val byNumber = playable.associateBy { it.number }
        for (segment in segments) {
            var position = segment.first
            while (position + 8 <= limit(segment.last + 1)) {
                val head = bytes(position, 8) ?: break
                val id = head.text(0)
                val size = head.u32(4)
                if (id == "LIST") {
                    position += 12
                    continue
                }
                if (size > MAX_SAMPLE || position + 8 + size > limit(Long.MAX_VALUE)) break
                val number = streamNumber(id)
                if (number != null && size > 0) {
                    val track = byNumber[number]
                    if (track != null) {
                        val key = track.type == AviTrackType.AUDIO || isKeyAt(track, position + 8, size.toInt())
                        result.getValue(number) += AviChunkRef(position, size.toInt(), key)
                    }
                }
                position += 8 + size + (size and 1)
            }
        }
        return result
    }

    private fun isKeyAt(track: AviTrack, payload: Long, size: Int): Boolean {
        val start = bytes(payload, minOf(size, KEY_PROBE)) ?: return false
        return AviFourCc.isKeyFrame(track.mimeType, start)
    }

    private inline fun forEachChunk(start: Long, end: Long, action: (id: String, payload: Long, size: Long) -> Unit) {
        var position = start
        while (position + 8 <= end) {
            val head = bytes(position, 8) ?: return
            val size = head.u32(4)
            action(head.text(0), position + 8, size)
            position += 8 + size + (size and 1)
        }
    }

    private fun limit(end: Long) = if (source.length >= 0) minOf(end, source.length) else end

    private fun bytes(position: Long, count: Int): ByteArray? {
        if (position < 0 || count < 0 || (source.length >= 0 && position + count > source.length)) return null
        val data = ByteArray(count)
        return data.takeIf { source.readFully(position, it) }
    }

    companion object {
        const val DEFAULT_SCAN_LIMIT = 512L * 1024 * 1024
        const val MAX_SAMPLE = 32L * 1024 * 1024
        private const val MAX_HEADER = 4L * 1024 * 1024
        private const val MAX_ENTRIES = 1_000_000L
        private const val MAX_SUPER_ENTRIES = 4096L
        private const val KEY_PROBE = 256

        /** "01wb" belongs to stream 1. Returns null for anything that is not stream data. */
        internal fun streamNumber(id: String): Int? {
            if (id.length != 4 || !id[0].isDigit() || !id[1].isDigit()) return null
            if (id.substring(2) !in setOf("dc", "db", "wb")) return null
            return id.substring(0, 2).toInt()
        }
    }
}

internal fun ByteArray.text(at: Int) = String(this, at, 4, Charsets.ISO_8859_1)
internal fun ByteArray.u16(at: Int) = (this[at].toInt() and 0xFF) or ((this[at + 1].toInt() and 0xFF) shl 8)
internal fun ByteArray.u32(at: Int): Long = u16(at).toLong() or (u16(at + 2).toLong() shl 16)
internal fun ByteArray.u64(at: Int): Long = u32(at) or (u32(at + 4) shl 32)
