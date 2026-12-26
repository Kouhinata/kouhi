package io.github.kouhinata.kouhi.core.database

import io.github.kouhinata.kouhi.core.database.entities.LibraryGroupEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryBackupDatabaseTest {
    private fun group(id: Long, parentId: Long?): LibraryGroupEntity =
        LibraryGroupEntity(
            id = id,
            name = "Group $id",
            parentId = parentId,
            sortOrder = 0,
            createdAt = 10L,
        )

    @Test
    fun parentGroupsAlwaysComeBeforeTheirChildrenRegardlessOfIdOrder() {
        val input = listOf(
            group(70, 60),
            group(50, null),
            group(60, 50),
            group(90, 60),
            group(80, null),
            group(40, 50),
        )
        val ordered = orderGroupsParentFirst(input)
        val position = ordered.mapIndexed { index, group -> group.id to index }.toMap()
        for (group in input) {
            val parent = group.parentId ?: continue
            assertEquals(true, position.getValue(parent) < position.getValue(group.id))
        }
        assertEquals(6, ordered.size)
        assertEquals(setOf(50L, 80L), ordered.take(2).map { it.id }.toSet())
    }

    @Test
    fun listWithNoGroupsAndSingleGroupAreUnchanged() {
        assertEquals(emptyList<LibraryGroupEntity>(), orderGroupsParentFirst(emptyList()))
        val one = listOf(group(1L, null))
        assertEquals(one, orderGroupsParentFirst(one))
    }

    @Test
    fun brokenGroupsStayInTheListSoSqliteRejectsThemInsteadOfDroppingRows() {
        val orphan = group(2L, 999L)
        val cycleA = group(3L, 4L)
        val cycleB = group(4L, 3L)
        val root = group(1L, null)
        val ordered = orderGroupsParentFirst(listOf(orphan, cycleA, cycleB, root))
        assertEquals(4, ordered.size)
        assertEquals(root, ordered.first())
    }
}
