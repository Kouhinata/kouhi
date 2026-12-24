package io.github.kouhinata.kouhi.core.player

import io.github.kouhinata.kouhi.core.player.container.Container
import io.github.kouhinata.kouhi.core.player.container.ContainerSniffer
import io.github.kouhinata.kouhi.core.player.decoder.DecoderMode
import io.github.kouhinata.kouhi.core.player.decoder.DecoderPolicy
import io.github.kouhinata.kouhi.core.player.decoder.FallbackPlanner
import io.github.kouhinata.kouhi.core.player.failure.CodecNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PolicyAndSnifferTest {
    private fun sniff(vararg parts: Any): Container {
        val bytes = parts.fold(ByteArray(0)) { acc, part ->
            acc + when (part) {
                is String -> part.toByteArray(Charsets.ISO_8859_1)
                is Int -> byteArrayOf(part.toByte())
                else -> part as ByteArray
            }
        }
        return ContainerSniffer.sniff(bytes)
    }

    @Test fun containersAreFoundByContent() {
        assertEquals(Container.AVI, sniff("RIFF", ByteArray(4), "AVI "))
        assertEquals(Container.MP4, sniff(0, 0, 0, 24, "ftypisom"))
        assertEquals(Container.MATROSKA, sniff(0x1A, 0x45, 0xDF, 0xA3, ByteArray(8), "matroska"))
        assertEquals(Container.WEBM, sniff(0x1A, 0x45, 0xDF, 0xA3, ByteArray(8), "webm"))
        assertEquals(Container.FLV, sniff("FLV", 1, 5))
        assertEquals(Container.MPEG_PS, sniff(0, 0, 1, 0xBA))
        assertEquals(Container.HLS, sniff("#EXTM3U\n"))
        assertEquals(Container.DASH, sniff("<?xml version=\"1.0\"?>\n<MPD>"))
        val ts = ByteArray(600).also { for (i in 0 until 600 step 188) it[i] = 0x47 }
        assertEquals(Container.MPEG_TS, ContainerSniffer.sniff(ts))
    }

    @Test fun junkAndShortInputAreUnknown() {
        assertEquals(Container.UNKNOWN, ContainerSniffer.sniff(ByteArray(0)))
        assertEquals(Container.UNKNOWN, sniff("G"))
        assertEquals(Container.UNKNOWN, sniff("this is not a video at all"))
        assertEquals(Container.UNKNOWN, sniff("RIFF", ByteArray(4), "WAVE"))
    }

    @Test fun softwareDecodersAreRecognised() {
        listOf("OMX.google.h264.decoder", "c2.android.avc.decoder", "c2.qti.hevc.decoder.sw")
            .forEach { assertEquals(it, true, DecoderPolicy.isSoftware(it)) }
        listOf("OMX.qcom.video.decoder.avc", "c2.exynos.h264.decoder", "c2.mtk.avc.decoder")
            .forEach { assertEquals(it, false, DecoderPolicy.isSoftware(it)) }
    }

    @Test fun modesFilterAndOrder() {
        val list = listOf("OMX.google.a", "OMX.qcom.b")
        fun arrange(mode: DecoderMode) = DecoderPolicy.arrange(list, mode) { DecoderPolicy.isSoftware(it) }
        assertEquals(listOf("OMX.qcom.b", "OMX.google.a"), arrange(DecoderMode.AUTO))
        assertEquals(listOf("OMX.qcom.b"), arrange(DecoderMode.HARDWARE))
        assertEquals(listOf("OMX.google.a"), arrange(DecoderMode.SOFTWARE))
    }

    @Test fun fallbackHappensOnceAndOnlyInAuto() {
        val planner = FallbackPlanner()
        assertEquals(DecoderMode.SOFTWARE, planner.next(DecoderMode.AUTO, DecoderMode.AUTO))
        assertNull(planner.next(DecoderMode.AUTO, DecoderMode.AUTO))
        assertNull(FallbackPlanner().next(DecoderMode.HARDWARE, DecoderMode.HARDWARE))
    }

    @Test fun codecNamesAreReadable() {
        assertEquals("DTS", CodecNames.of("audio/vnd.dts"))
        assertEquals("unknown codec", CodecNames.of(null))
    }
}
