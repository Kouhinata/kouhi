package io.github.kouhinata.kouhi.core.database

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryWorkLockTest {
    @Test
    fun importBlocksBackupUntilReleased() {
        val lock = LibraryWorkLock()
        val lease = lock.tryBegin(LibraryWorkKind.IMPORT)

        assertNotNull(lease)
        assertEquals(LibraryWorkKind.IMPORT, lock.owner.value)
        assertNull(lock.tryBegin(LibraryWorkKind.BACKUP))

        lease!!.release()
        assertNull(lock.owner.value)
        val backup = lock.tryBegin(LibraryWorkKind.BACKUP)
        assertNotNull(backup)
        assertEquals(LibraryWorkKind.BACKUP, lock.owner.value)
        backup!!.release()
    }

    @Test
    fun backupBlocksImportUntilReleased() {
        val lock = LibraryWorkLock()
        val backup = lock.tryBegin(LibraryWorkKind.BACKUP)

        assertNotNull(backup)
        assertEquals(LibraryWorkKind.BACKUP, lock.owner.value)
        assertNull(lock.tryBegin(LibraryWorkKind.IMPORT))

        backup!!.release()
        assertNull(lock.owner.value)
        val import = lock.tryBegin(LibraryWorkKind.IMPORT)
        assertNotNull(import)
        assertEquals(LibraryWorkKind.IMPORT, lock.owner.value)
        import!!.release()
    }

    @Test
    fun sameKindWorkNestsAndUnblocksOnlyAfterTheLastRelease() {
        val lock = LibraryWorkLock()
        val first = lock.tryBegin(LibraryWorkKind.IMPORT)
        val second = lock.tryBegin(LibraryWorkKind.IMPORT)

        assertNotNull(first)
        assertNotNull(second)
        assertEquals(LibraryWorkKind.IMPORT, lock.owner.value)
        assertNull(lock.tryBegin(LibraryWorkKind.BACKUP))

        first!!.release()
        assertEquals(LibraryWorkKind.IMPORT, lock.owner.value)
        assertNull(lock.tryBegin(LibraryWorkKind.BACKUP))

        second!!.release()
        assertNull(lock.owner.value)
        val backup = lock.tryBegin(LibraryWorkKind.BACKUP)
        assertNotNull(backup)
        backup!!.release()
    }

    @Test
    fun repeatedReleaseNeverFreesAnotherOwnersLease() {
        val lock = LibraryWorkLock()
        val import = lock.tryBegin(LibraryWorkKind.IMPORT)!!
        import.release()
        assertEquals(LibraryWorkKind.BACKUP, lock.tryBegin(LibraryWorkKind.BACKUP)?.kind)
        import.release()
        assertEquals(LibraryWorkKind.BACKUP, lock.owner.value)
    }
}
