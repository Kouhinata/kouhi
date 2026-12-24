package io.github.kouhinata.kouhi.core.player.avi

import io.github.kouhinata.kouhi.core.player.avi.AviFixture.Index
import org.junit.Assert.assertEquals
import org.junit.Test

class AviDemuxerTest {
    private class Stream(private val data: ByteArray, start: Long) : ForwardInput {
        override var position = start
        override val length = data.size.toLong()
        override fun skip(count: Long) {
            require(count >= 0)
            position += count
        }

        override fun read(dest: ByteArray, offset: Int, count: Int): Boolean {
            if (position + count > length) return false
            data.copyInto(dest, offset, position.toInt(), position.toInt() + count)
            position += count
            return true
        }
    }

    private class Collector : AviDemuxer.Output {
        var file: AviFile? = null
        val samples = mutableListOf<Pair<AviSample, ByteArray>>()
        override fun onFile(file: AviFile) {
            this.file = file
        }

        override fun onSample(sample: AviSample, data: ByteArray) {
            samples += sample to data
        }
    }

    private fun drain(demuxer: AviDemuxer, data: ByteArray) {
        var input = Stream(data, 0)
        repeat(1000) {
            when (val step = demuxer.step(input)) {
                AviDemuxer.Step.End -> return
                AviDemuxer.Step.Continue -> Unit
                is AviDemuxer.Step.SeekTo -> input = Stream(data, step.position)
            }
        }
        error("demuxer does not end")
    }

    @Test fun matchesDirectReadingThroughSeeks() {
        for (index in Index.entries) {
            val data = AviFixture.build(index = index, extraSegments = 1)
            val collector = Collector()
            drain(AviDemuxer(collector), data)
            val source = AviFixture.Bytes(data)
            val reader = AviParser(source).parse().reader(source)
            val expected = generateSequence { reader.next() }.toList()
            assertEquals(index.name, expected.map { it.position to it.timeUs }, collector.samples.map { it.first.position to it.first.timeUs })
            for ((sample, bytes) in collector.samples) {
                val at = sample.position.toInt()
                assertEquals(data.copyOfRange(at, at + sample.size).toList(), bytes.toList())
            }
        }
    }

    @Test fun seekContinuesFromKeyFrame() {
        val data = AviFixture.build()
        val collector = Collector()
        val demuxer = AviDemuxer(collector)
        drain(demuxer, data)
        collector.samples.clear()
        demuxer.seek(collector.file!!.seek(200_000).position, 200_000)
        drain(demuxer, data)
        assertEquals(200_000L, collector.samples.first { it.first.track.type == AviTrackType.VIDEO }.first.timeUs)
    }
}
