package io.github.kouhinata.kouhi.core.player.avi

/** A stream that only moves forward. A new one is handed over after every seek. */
interface ForwardInput {
    val position: Long
    val length: Long
    fun skip(count: Long)
    /** Returns false if the input ends first. */
    fun read(dest: ByteArray, offset: Int, count: Int): Boolean
}

class SeekNeeded(val position: Long) : RuntimeException(null, null, false, false)

/**
 * Random access on top of a forward stream. Going back, or far ahead, throws [SeekNeeded]; the
 * caller seeks and repeats the operation. While [remember] is true every read is kept, so a
 * repeated parse does not ask for the same bytes again.
 */
class ResumableSource : ByteSource {
    var input: ForwardInput? = null
    var remember = true
        set(value) {
            field = value
            if (!value) memory.clear()
        }
    override var length = -1L
        private set
    private val memory = HashMap<Long, ByteArray>()
    private var tail = ByteArray(0)
    private var tailStart = 0L

    fun attach(next: ForwardInput) {
        input = next
        length = next.length
    }

    override fun readFully(position: Long, dest: ByteArray, count: Int): Boolean {
        memory[position]?.takeIf { it.size >= count }?.let {
            it.copyInto(dest, 0, 0, count)
            return true
        }
        val stream = checkNotNull(input)
        var done = 0
        // Bytes just read are kept, so that a payload can be read again after probing its start.
        if (position >= tailStart && position < tailStart + tail.size && tailStart + tail.size == stream.position) {
            done = minOf(count, (tailStart + tail.size - position).toInt())
            val from = (position - tailStart).toInt()
            tail.copyInto(dest, 0, from, from + done)
        }
        if (done < count) {
            val target = position + done
            if (target < stream.position || target - stream.position > MAX_SKIP) throw SeekNeeded(position)
            stream.skip(target - stream.position)
            if (!stream.read(dest, done, count - done)) return false
        }
        if (stream.position == position + count && count <= MAX_TAIL) {
            tail = dest.copyOf(count)
            tailStart = position
        }
        if (remember) memory[position] = dest.copyOf(count)
        return true
    }

    private companion object {
        const val MAX_SKIP = 256L * 1024
        const val MAX_TAIL = 4096
    }
}
