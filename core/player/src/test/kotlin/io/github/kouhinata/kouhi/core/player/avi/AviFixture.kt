package io.github.kouhinata.kouhi.core.player.avi

import java.io.ByteArrayOutputStream

/** Builds small AVI files in memory, so no third-party media is stored in the repository. */
object AviFixture {
    class Bytes(private val data: ByteArray) : ByteSource {
        override val length = data.size.toLong()
        override fun readFully(position: Long, dest: ByteArray, count: Int): Boolean {
            if (position < 0 || position + count > length) return false
            data.copyInto(dest, 0, position.toInt(), position.toInt() + count)
            return true
        }
    }

    enum class Index { LEGACY, LEGACY_ABSOLUTE, BROKEN, NONE }

    private fun le32(value: Long) = ByteArray(4) { (value ushr (8 * it)).toByte() }
    private fun le16(value: Int) = ByteArray(2) { (value ushr (8 * it)).toByte() }
    private fun ascii(text: String) = text.toByteArray(Charsets.ISO_8859_1)

    fun chunk(id: String, payload: ByteArray): ByteArray =
        ascii(id) + le32(payload.size.toLong()) + payload + ByteArray(payload.size and 1)

    private fun list(type: String, body: ByteArray, id: String = "LIST") = chunk(id, ascii(type) + body)

    private fun strh(type: String, scale: Int, rate: Int, sampleSize: Int) = chunk(
        "strh",
        ascii(type) + ByteArray(16) + le32(scale.toLong()) + le32(rate.toLong()) + ByteArray(16) +
            le32(sampleSize.toLong()) + ByteArray(8),
    )

    private fun video(code: String) = list(
        "strl",
        strh("vids", 1, 25, 0) +
            chunk("strf", le32(40) + le32(320) + le32(240) + le16(1) + le16(24) + ascii(code) + ByteArray(20)),
    )

    private fun audio(tag: Int) = list(
        "strl",
        strh("auds", 1152, 48000, 0) +
            chunk("strf", le16(tag) + le16(2) + le32(48000) + le32(16000) + le16(1152) + le16(0)),
    )

    /** An MPEG-4 frame: VOP start code followed by the coding type. */
    fun frame(key: Boolean) = byteArrayOf(0, 0, 1, 0xB6.toByte(), if (key) 0x10 else 0x50, 7, 7)

    fun build(
        videoCode: String = "XVID",
        audioTag: Int? = 0x55,
        frames: Int = 10,
        index: Index = Index.LEGACY,
        extraSegments: Int = 0,
    ): ByteArray {
        val header = list("hdrl", chunk("avih", ByteArray(56)) + video(videoCode) + (audioTag?.let(::audio) ?: ByteArray(0)))
        val movi = ByteArrayOutputStream()
        val entries = ByteArrayOutputStream()
        fun add(id: String, payload: ByteArray, key: Boolean) {
            entries.write(ascii(id) + le32(if (key) 16 else 0) + le32(4L + movi.size()) + le32(payload.size.toLong()))
            movi.write(chunk(id, payload))
        }
        for (i in 0 until frames) {
            add("00dc", frame(i % 5 == 0), i % 5 == 0)
            if (audioTag != null) add("01wb", ByteArray(100) { 1 }, true)
        }
        var idx = entries.toByteArray()
        // The movi fourCC sits 8 bytes into the list, which follows the 12 byte RIFF header.
        val moviFourCc = 12L + header.size + 8
        if (index == Index.LEGACY_ABSOLUTE || index == Index.BROKEN) {
            val shift = if (index == Index.BROKEN) 3L else moviFourCc
            idx = idx.copyOf()
            for (at in idx.indices step 16) le32(idx.u32(at + 8) + shift).copyInto(idx, at + 8)
        }
        val body = header + list("movi", movi.toByteArray()) +
            if (index == Index.NONE) ByteArray(0) else chunk("idx1", idx)
        var file = list("AVI ", body, "RIFF")
        repeat(extraSegments) {
            val more = (0 until 5).fold(ByteArray(0)) { acc, i -> acc + chunk("00dc", frame(i == 0)) }
            file += list("AVIX", list("movi", more), "RIFF")
        }
        return file
    }
}
