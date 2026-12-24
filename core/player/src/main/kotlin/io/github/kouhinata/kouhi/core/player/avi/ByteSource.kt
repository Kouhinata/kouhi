package io.github.kouhinata.kouhi.core.player.avi

/**
 * Random access to a file. [length] is -1 when unknown. [readFully] returns false, leaving
 * [dest] unspecified, when the file ends first.
 */
interface ByteSource {
    val length: Long
    fun readFully(position: Long, dest: ByteArray, count: Int = dest.size): Boolean
}
