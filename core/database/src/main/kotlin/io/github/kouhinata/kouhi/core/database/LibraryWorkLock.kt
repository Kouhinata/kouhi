package io.github.kouhinata.kouhi.core.database

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The two kinds of library-wide work that never run at the same time (T-109 F-02). */
enum class LibraryWorkKind {
    IMPORT,
    BACKUP,
}

/**
 * One app-wide lock between library imports/pasted text and backup save/restore (T-109 F-02).
 * Work of the same kind may nest (for example queued picks); the other kind is refused
 * immediately so callers can disable the action and explain why instead of interleaving.
 */
class LibraryWorkLock {
    private val monitor = Any()
    private var current: LibraryWorkKind? = null
    private var leases = 0
    private val _owner = MutableStateFlow<LibraryWorkKind?>(null)
    val owner: StateFlow<LibraryWorkKind?> = _owner.asStateFlow()

    /** Returns a lease when [kind] may run now, or null while the other kind holds the lock. */
    fun tryBegin(kind: LibraryWorkKind): LibraryWorkLease? = synchronized(monitor) {
        val holder = current
        if (holder != null && holder != kind) return null
        current = kind
        leases++
        _owner.value = kind
        LibraryWorkLease(this, kind)
    }

    internal fun release(kind: LibraryWorkKind) {
        synchronized(monitor) {
            if (current != kind || leases == 0) return
            leases--
            if (leases == 0) {
                current = null
                _owner.value = null
            }
        }
    }
}

/** One holder's claim on [LibraryWorkLock]; [release] is safe to call more than once. */
class LibraryWorkLease internal constructor(
    private val lock: LibraryWorkLock,
    val kind: LibraryWorkKind,
) {
    private val released = AtomicBoolean(false)

    fun release() {
        if (released.compareAndSet(false, true)) {
            lock.release(kind)
        }
    }
}
