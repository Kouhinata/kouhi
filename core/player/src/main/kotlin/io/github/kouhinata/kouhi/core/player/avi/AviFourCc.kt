package io.github.kouhinata.kouhi.core.player.avi

import io.github.kouhinata.kouhi.core.player.failure.CodecNames

internal object AviFourCc {
    /** AVI codes are case-insensitive in practice, so they are compared in upper case. */
    fun videoMime(code: String): String? = when (code.uppercase()) {
        "H264", "X264", "AVC1", "DAVC" -> "video/avc"
        "HEVC", "H265", "HVC1", "HEV1" -> "video/hevc"
        "XVID", "DIVX", "DX50", "FMP4", "MP4V", "3IV2", "DIV5", "DIV6" -> "video/mp4v-es"
        "MJPG" -> "video/mjpeg"
        "VP80" -> "video/x-vnd.on2.vp8"
        "VP90" -> "video/x-vnd.on2.vp9"
        "AV01" -> "video/av01"
        "MPG2", "MPEG" -> "video/mpeg2"
        "MP42", "DIV2" -> "video/mp42"
        "MP43", "DIV3", "DIV4" -> "video/mp43"
        else -> null
    }

    fun audioMime(tag: Int): String? = when (tag) {
        0x1 -> "audio/raw"
        0x50, 0x55 -> "audio/mpeg"
        0xFF, 0x1610 -> "audio/mp4a-latm"
        0x2000 -> "audio/ac3"
        0x2001 -> "audio/vnd.dts"
        else -> null
    }

    fun videoName(code: String): String =
        videoMime(code)?.let { CodecNames.of(it) } ?: CodecNames.ofAviVideo(code)

    fun audioName(tag: Int): String = audioMime(tag)?.let { CodecNames.of(it) } ?: CodecNames.ofWaveTag(tag)

    /** Reads the start of a sample to tell whether it can be decoded on its own. */
    fun isKeyFrame(mimeType: String?, data: ByteArray): Boolean {
        if (mimeType != "video/avc" && mimeType != "video/mp4v-es" && mimeType != "video/hevc") return true
        var i = 0
        while (i + 3 < data.size) {
            if (data[i].toInt() == 0 && data[i + 1].toInt() == 0 && data[i + 2].toInt() == 1) {
                val code = data[i + 3].toInt() and 0xFF
                when (mimeType) {
                    "video/avc" -> {
                        val type = code and 0x1F
                        if (type == 5) return true
                        if (type == 1) return false
                    }
                    "video/hevc" -> {
                        val type = (code shr 1) and 0x3F
                        if (type in 16..21) return true
                        if (type in 0..9) return false
                    }
                    else -> if (code == 0xB6 && i + 4 < data.size) return (data[i + 4].toInt() and 0xC0) == 0
                }
                i += 3
            }
            i++
        }
        return false
    }
}
