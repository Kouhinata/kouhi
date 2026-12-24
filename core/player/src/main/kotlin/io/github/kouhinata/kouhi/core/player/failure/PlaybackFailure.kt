package io.github.kouhinata.kouhi.core.player.failure

/** Why something cannot be played. The UI turns each case into a sentence (K-09). */
sealed interface PlaybackFailure {
    data class UnsupportedContainer(val fileName: String, val detected: String) : PlaybackFailure
    data class UnknownContainer(val fileName: String) : PlaybackFailure
    data class NoDecoder(val kind: TrackKind, val codec: String) : PlaybackFailure
    data class DecoderFailed(val kind: TrackKind, val codec: String, val decoder: String?, val detail: String) : PlaybackFailure
    data class NoSoftwareDecoder(val codec: String) : PlaybackFailure
    data class NoHardwareDecoder(val codec: String) : PlaybackFailure
    data class BrokenFile(val fileName: String, val detected: String, val detail: String) : PlaybackFailure
}

enum class TrackKind { VIDEO, AUDIO, SUBTITLE }

/** Human codec names for MIME types and AVI codes, so messages never show raw identifiers. */
object CodecNames {
    private val byMime = mapOf(
        "video/avc" to "H.264", "video/hevc" to "H.265/HEVC", "video/av01" to "AV1",
        "video/x-vnd.on2.vp8" to "VP8", "video/x-vnd.on2.vp9" to "VP9",
        "video/mp4v-es" to "MPEG-4 (DivX/Xvid)", "video/mpeg2" to "MPEG-2", "video/mjpeg" to "Motion JPEG",
        "video/wvc1" to "VC-1", "video/x-ms-wmv" to "WMV", "video/mp42" to "MS MPEG-4 v2",
        "video/mp43" to "MS MPEG-4 v3", "video/dolby-vision" to "Dolby Vision",
        "audio/mp4a-latm" to "AAC", "audio/mpeg" to "MP3", "audio/ac3" to "Dolby Digital (AC-3)",
        "audio/eac3" to "Dolby Digital Plus (E-AC-3)", "audio/eac3-joc" to "Dolby Atmos (E-AC-3 JOC)",
        "audio/vnd.dts" to "DTS", "audio/vnd.dts.hd" to "DTS-HD", "audio/true-hd" to "Dolby TrueHD",
        "audio/alac" to "Apple Lossless (ALAC)", "audio/x-ms-wma" to "WMA", "audio/flac" to "FLAC",
        "audio/opus" to "Opus", "audio/vorbis" to "Vorbis", "audio/raw" to "PCM",
        "application/pgs" to "PGS image subtitles", "application/vobsub" to "VobSub image subtitles",
        "application/dvbsubs" to "DVB image subtitles",
    )

    fun of(mimeType: String?): String = mimeType?.let { byMime[it.lowercase()] ?: it } ?: "unknown codec"

    fun ofAviVideo(fourCc: String): String = when (fourCc.uppercase()) {
        "WMV1", "WMV2", "WMV3" -> "WMV ($fourCc)"
        "WVC1", "WMVA" -> "VC-1 ($fourCc)"
        "RV10", "RV20", "RV30", "RV40" -> "RealVideo ($fourCc)"
        "DIV3", "DIV4", "MP43" -> "MS MPEG-4 v3 ($fourCc)"
        "MP42", "DIV2" -> "MS MPEG-4 v2 ($fourCc)"
        else -> "video codec $fourCc"
    }

    fun ofWaveTag(tag: Int): String = when (tag) {
        0x160, 0x161, 0x162, 0x163 -> "WMA"
        0x11 -> "IMA ADPCM"
        0x2 -> "Microsoft ADPCM"
        0x6 -> "A-law PCM"
        0x7 -> "mu-law PCM"
        0x3 -> "floating-point PCM"
        0xFFFE -> "extensible audio"
        else -> "audio format 0x" + tag.toString(16)
    }
}
