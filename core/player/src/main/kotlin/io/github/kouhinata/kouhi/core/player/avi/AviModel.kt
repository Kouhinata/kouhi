package io.github.kouhinata.kouhi.core.player.avi

enum class AviTrackType { VIDEO, AUDIO }

/** One playable stream. [mimeType] is null when the codec is not one Android knows. */
data class AviTrack(
    val number: Int,
    val type: AviTrackType,
    val mimeType: String?,
    val codecName: String,
    val scale: Long,
    val rate: Long,
    val sampleSize: Int,
    val blockAlign: Int,
    val width: Int = 0,
    val height: Int = 0,
    val channels: Int = 0,
    val sampleRate: Int = 0,
    val bitsPerSample: Int = 0,
    val codecData: ByteArray = ByteArray(0),
    val name: String? = null,
)

/** Position of one chunk header and the size of its payload. */
data class AviChunkRef(val position: Long, val size: Int, val keyFrame: Boolean)

enum class AviSeeking { OPENDML_INDEX, LEGACY_INDEX, SCANNED, NOT_SEEKABLE }

class AviException(message: String) : Exception(message)
