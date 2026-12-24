package io.github.kouhinata.kouhi.core.player.container

/** Container detected from the first bytes of a file, never from its name. */
enum class Container(val label: String, val playable: Boolean) {
    MP4("MP4/MOV", true),
    MATROSKA("MKV", true),
    WEBM("WebM", true),
    AVI("AVI", true),
    MPEG_TS("MPEG-TS", true),
    MPEG_PS("MPEG-PS", true),
    FLV("FLV", true),
    OGG("Ogg", true),
    HLS("HLS playlist", true),
    DASH("DASH manifest", true),
    ASF("WMV/ASF", false),
    REAL_MEDIA("RealMedia", false),
    UNKNOWN("unknown", false),
}

object ContainerSniffer {
    /** Enough for five 192-byte transport packets and an EBML header. */
    const val SNIFF_BYTES = 1024

    private val QUICKTIME_ATOMS = setOf("ftyp", "moov", "mdat", "wide", "free", "skip", "pnot")

    fun sniff(head: ByteArray): Container = when {
        head.matches(0, "RIFF") && head.matches(8, "AVI ") -> Container.AVI
        head.matches(0, byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())) ->
            if (head.indexOfAscii("webm", limit = 64) >= 0) Container.WEBM else Container.MATROSKA
        isIsoBaseMedia(head) -> Container.MP4
        head.matches(0, "FLV") && head.size > 3 && head[3].toInt() == 1 -> Container.FLV
        head.matches(0, byteArrayOf(0, 0, 1, 0xBA.toByte())) -> Container.MPEG_PS
        head.matches(0, "OggS") -> Container.OGG
        head.matches(0, byteArrayOf(0x30, 0x26, 0xB2.toByte(), 0x75, 0x8E.toByte(), 0x66, 0xCF.toByte(), 0x11)) -> Container.ASF
        head.matches(0, ".RMF") -> Container.REAL_MEDIA
        isTransportStream(head, 0, 188) || isTransportStream(head, 4, 192) -> Container.MPEG_TS
        else -> sniffText(head)
    }

    private fun sniffText(head: ByteArray): Container {
        val text = head.decodeToString().removePrefix("\uFEFF").trimStart()
        return when {
            text.startsWith("#EXTM3U") -> Container.HLS
            text.startsWith("<MPD") || (text.startsWith("<?xml") && "<MPD" in text) -> Container.DASH
            else -> Container.UNKNOWN
        }
    }

    private fun isIsoBaseMedia(head: ByteArray): Boolean {
        if (head.size < 8) return false
        val type = String(head, 4, 4, Charsets.ISO_8859_1)
        if (type !in QUICKTIME_ATOMS) return false
        // Box size is 1 (64-bit follows), 0 (to end of file) or at least a header.
        var size = 0L
        for (i in 0..3) size = (size shl 8) or (head[i].toLong() and 0xFF)
        return size == 0L || size == 1L || size >= 8L
    }

    /** A sync byte at three or more consecutive packet starts. */
    private fun isTransportStream(head: ByteArray, start: Int, packet: Int): Boolean {
        var position = start
        var packets = 0
        while (position < head.size && packets < 5) {
            if (head[position].toInt() != 0x47) return false
            position += packet
            packets++
        }
        return packets >= 3
    }

    private fun ByteArray.matches(offset: Int, ascii: String) = matches(offset, ascii.toByteArray(Charsets.ISO_8859_1))

    private fun ByteArray.matches(offset: Int, magic: ByteArray): Boolean =
        size >= offset + magic.size && magic.indices.all { this[offset + it] == magic[it] }

    private fun ByteArray.indexOfAscii(word: String, limit: Int): Int =
        (0..minOf(limit, size - word.length)).firstOrNull { matches(it, word) } ?: -1
}
