package io.github.kouhinata.kouhi.core.player.decoder

/** The user's choice for FR-025. */
enum class DecoderMode { AUTO, HARDWARE, SOFTWARE }

object DecoderPolicy {
    /**
     * [platformSoftwareOnly] is what Android reports. The name check covers Android 8 and 9,
     * where the platform cannot be asked.
     */
    fun isSoftware(name: String, platformSoftwareOnly: Boolean = false): Boolean {
        val lower = name.lowercase()
        return platformSoftwareOnly ||
            lower.startsWith("omx.google.") || lower.startsWith("c2.android.") || lower.startsWith("c2.google.") ||
            lower.startsWith("omx.ffmpeg.") || ".sw." in lower || lower.endsWith(".sw") ||
            !(lower.startsWith("omx.") || lower.startsWith("c2."))
    }

    /** Keeps the platform's priority order inside each group. */
    fun <T> arrange(decoders: List<T>, mode: DecoderMode, isSoftware: (T) -> Boolean): List<T> = when (mode) {
        DecoderMode.AUTO -> decoders.sortedBy { isSoftware(it) }
        DecoderMode.HARDWARE -> decoders.filterNot(isSoftware)
        DecoderMode.SOFTWARE -> decoders.filter(isSoftware)
    }
}

/**
 * Decides what to try after a decoder error. In AUTO the software decoder is tried once.
 * A mode the user picked is never changed behind their back.
 */
class FallbackPlanner {
    private var triedSoftware = false

    fun next(requested: DecoderMode, running: DecoderMode): DecoderMode? {
        if (requested != DecoderMode.AUTO || running == DecoderMode.SOFTWARE || triedSoftware) return null
        triedSoftware = true
        return DecoderMode.SOFTWARE
    }

    fun reset() {
        triedSoftware = false
    }
}
