package io.github.kouhinata.kouhi.core.player.avi

import io.github.kouhinata.kouhi.core.player.avi.AviFixture.Index
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AviParserTest {
    private fun parse(data: ByteArray, scanLimit: Long = AviParser.DEFAULT_SCAN_LIMIT) =
        AviParser(AviFixture.Bytes(data), scanLimit).parse()

    private fun samples(file: AviFile, data: ByteArray, from: AviCursor = file.start): List<AviSample> {
        val reader = file.reader(AviFixture.Bytes(data), from)
        return generateSequence { reader.next() }.toList()
    }

    private fun video(list: List<AviSample>) = list.filter { it.track.type == AviTrackType.VIDEO }

    @Test fun normalFileUsesLegacyIndex() {
        val data = AviFixture.build()
        val file = parse(data)
        assertEquals(AviSeeking.LEGACY_INDEX, file.seeking)
        assertEquals(400_000L, file.durationUs)
        val video = video(samples(file, data))
        assertEquals(10, video.size)
        assertEquals(listOf(0, 5), video.indices.filter { video[it].keyFrame })
    }

    @Test fun variableBitrateAudioIsTimedPerFrame() {
        val data = AviFixture.build()
        val audio = samples(parse(data), data).filter { it.track.type == AviTrackType.AUDIO }
        assertEquals(listOf(0L, 24_000L, 48_000L), audio.take(3).map { it.timeUs })
    }

    @Test fun absoluteIndexOffsetsAreRecognised() {
        assertEquals(AviSeeking.LEGACY_INDEX, parse(AviFixture.build(index = Index.LEGACY_ABSOLUTE)).seeking)
    }

    @Test fun brokenOrMissingIndexIsRebuiltByScanning() {
        for (index in listOf(Index.BROKEN, Index.NONE)) {
            val data = AviFixture.build(index = index)
            val file = parse(data)
            assertEquals(AviSeeking.SCANNED, file.seeking)
            val video = video(samples(file, data))
            assertEquals(listOf(0, 5), video.indices.filter { video[it].keyFrame })
        }
    }

    @Test fun largeFileWithoutIndexSaysItCannotSeek() {
        assertEquals(AviSeeking.NOT_SEEKABLE, parse(AviFixture.build(index = Index.NONE), scanLimit = 10).seeking)
    }

    @Test fun openDmlSegmentsAreRead() {
        val data = AviFixture.build(extraSegments = 2)
        val file = parse(data)
        assertEquals(20, video(samples(file, data)).size)
        assertEquals(800_000L, file.durationUs)
    }

    @Test fun seekStartsAtTheKeyFrameBefore() {
        val data = AviFixture.build()
        val file = parse(data)
        val cursor = file.seek(320_000)
        assertEquals(200_000L, cursor.timeUs)
        val first = video(samples(file, data, cursor)).first()
        assertTrue(first.keyFrame)
        assertEquals(200_000L, first.timeUs)
    }

    @Test fun lowerCaseCodesAreAccepted() {
        assertEquals("video/mp42", parse(AviFixture.build(videoCode = "mp42")).playableTracks.first().mimeType)
    }

    @Test fun unknownAudioIsReportedByName() {
        val file = parse(AviFixture.build(audioTag = 0x161))
        assertEquals(listOf("WMA"), file.droppedTracks.map { it.codecName })
    }

    @Test fun nothingPlayableFailsWithCodecName() {
        val error = assertThrows(AviException::class.java) { parse(AviFixture.build(videoCode = "WMV3", audioTag = null)) }
        assertTrue(error.message!!.contains("WMV"))
    }

    @Test fun cutOffAndDamagedFilesNeverCrash() {
        val whole = AviFixture.build(extraSegments = 1)
        val random = Random(7)
        val damaged = (0 until whole.size).map { whole.copyOf(it) } +
            (0 until 4000).map { whole.copyOf().also { d -> repeat(4) { d[random.nextInt(d.size)] = random.nextInt().toByte() } } }
        for (data in damaged) {
            try {
                val file = parse(data)
                val reader = file.reader(AviFixture.Bytes(data), file.seek(200_000))
                var count = 0
                while (reader.next() != null) check(++count < 10_000) { "reader does not end" }
            } catch (expected: AviException) {
                assertTrue(expected.message!!.isNotBlank())
            }
        }
    }
}
