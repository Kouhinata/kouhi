package io.github.kouhinata.kouhi.core.player.avi

/** Drives [AviParser] over a forward stream, one step at a time. */
class AviDemuxer(private val output: Output, private val scanLimit: Long = AviParser.DEFAULT_SCAN_LIMIT) {
    interface Output {
        fun onFile(file: AviFile)
        fun onSample(sample: AviSample, data: ByteArray)
    }

    sealed interface Step {
        data object Continue : Step
        data object End : Step
        data class SeekTo(val position: Long) : Step
    }

    private val source = ResumableSource()
    private var file: AviFile? = null
    private var reader: AviFile.SampleReader? = null
    private var pending: AviSample? = null

    fun step(input: ForwardInput): Step {
        source.attach(input)
        return try {
            val current = file
            if (current == null) {
                val parsed = AviParser(source, scanLimit).parse()
                file = parsed
                source.remember = false
                reader = parsed.reader(source)
                output.onFile(parsed)
                Step.Continue
            } else {
                readSample()
            }
        } catch (seek: SeekNeeded) {
            Step.SeekTo(seek.position)
        }
    }

    private fun readSample(): Step {
        val sample = pending ?: reader?.next() ?: return Step.End
        pending = sample
        val data = ByteArray(sample.size)
        if (!source.readFully(sample.position, data)) return Step.End
        pending = null
        output.onSample(sample, data)
        return Step.Continue
    }

    /** Called when the player seeks to [timeUs]; position 0 means the beginning. */
    fun seek(position: Long, timeUs: Long) {
        pending = null
        val parsed = file ?: return
        reader = parsed.reader(source, if (position == 0L) parsed.start else parsed.seek(timeUs))
    }
}
