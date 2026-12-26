package io.github.kouhinata.kouhi.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySearchSortFilterTest {
    private val novels = setOf(10L)
    private val manga = setOf(11L)
    private val filmNight = setOf(12L)

    private fun item(
        id: Long,
        title: String,
        author: String? = null,
        kind: LibraryKind = LibraryKind.BOOK,
        groupIds: Set<Long> = emptySet(),
        status: String? = null,
        tags: List<String> = emptyList(),
    ) = LibraryItemUi(
        id = id,
        title = title,
        author = author,
        kind = kind,
        format = "EPUB",
        coverPath = null,
        groupIds = groupIds,
        statusName = status,
        tags = tags,
    )

    private fun sampleLibrary(): List<LibraryItemUi> = listOf(
        item(1, "The Glass Orchard", "Ilse Marchetti", LibraryKind.BOOK, novels, "Reading", listOf("Fantasy", "Slow burn")),
        item(2, "Salt & Ember", "Yara Benítez", LibraryKind.BOOK, novels, "On hold", listOf("Fantasy")),
        item(3, "Nine Tides of Sora", "Rin Amagi", LibraryKind.COMIC, manga, "Reading", listOf("Adventure")),
        item(4, "Paper Lanterns", "Studio Kagerou", LibraryKind.COMIC, manga, null, listOf("Slice of life")),
        item(5, "The Longest Monsoon", "Aparna Rao", LibraryKind.BOOK, novels, null, emptyList()),
        item(6, "Static Garden", "Pale Fox Studio", LibraryKind.VIDEO, filmNight, null, listOf("Animation", "Sci-fi")),
        item(7, "Quiet Harbour", "Mei Lin", LibraryKind.BOOK, novels, "Finished", listOf("Slice of life")),
        item(8, "Moth & Moon", "Toru Ishii", LibraryKind.COMIC, emptySet(), null, emptyList()),
    )

    private val sampleGroups = listOf(
        LibraryGroupUi(10L, "Novels", 4),
        LibraryGroupUi(11L, "Manga", 2),
        LibraryGroupUi(12L, "Film Night", 1),
    )

    private fun sampleState(): LibraryUiState =
        LibraryUiState().withLibrary(sampleLibrary(), sampleGroups)

    @Test
    fun searchMatchesTitleAndAuthorIgnoringCaseAndSpaces() {
        assertEquals(
            listOf("The Glass Orchard"),
            sampleState().withSearchQuery("glass").visibleItems.map { it.title },
        )
        assertEquals(
            listOf("Static Garden"),
            sampleState().withSearchQuery("PALE").visibleItems.map { it.title },
        )
        assertEquals(
            listOf("Salt & Ember"),
            sampleState().withSearchQuery("  ember  ").visibleItems.map { it.title },
        )
        val blank = sampleState().withSearchQuery("   ")
        assertEquals(8, blank.visibleItems.size)
        assertFalse(blank.hasActiveSearch)
        assertNull(blank.noResults)
    }

    @Test
    fun searchIgnoresAccentsAndNeverRewritesStoredOrShownText() {
        val library = sampleLibrary() + item(
            9,
            "Café at Dawn",
            "José Álvarez",
            LibraryKind.BOOK,
            emptySet(),
            null,
            listOf("Slice of life"),
        )
        val base = LibraryUiState().withLibrary(library, sampleGroups)

        val byAuthor = base.withSearchQuery("Benitez")
        assertEquals(listOf("Salt & Ember"), byAuthor.visibleItems.map { it.title })
        assertEquals("Yara Benítez", byAuthor.visibleItems.single().author)
        assertEquals(library, byAuthor.items)

        val accentedAuthor = base.withSearchQuery("BENÍTEZ")
        assertEquals(listOf("Salt & Ember"), accentedAuthor.visibleItems.map { it.title })

        val decomposed = base.withSearchQuery("Beni\u0301tez")
        assertEquals(listOf("Salt & Ember"), decomposed.visibleItems.map { it.title })

        val byTitle = base.withSearchQuery("cafe")
        assertEquals(listOf("Café at Dawn"), byTitle.visibleItems.map { it.title })
        assertEquals("Café at Dawn", byTitle.visibleItems.single().title)

        val byFoldedAuthor = base.withSearchQuery("jose alvarez")
        assertEquals(listOf("Café at Dawn"), byFoldedAuthor.visibleItems.map { it.title })
        assertEquals("José Álvarez", byFoldedAuthor.visibleItems.single().author)
    }

    @Test
    fun searchKeepsJapaneseDakutenAndOtherNonLatinMarks() {
        assertEquals("はは", librarySearchKey("はは"))
        assertEquals("は\u3099は\u3099", librarySearchKey("ばば"))
        assertFalse(librarySearchKey("はは") == librarySearchKey("ばば"))
        assertFalse(librarySearchKey("क़") == librarySearchKey("क"))

        val library = listOf(
            item(1, "はは"),
            item(2, "ばば"),
        )
        val base = LibraryUiState().withLibrary(library, emptyList())

        assertEquals(listOf("はは"), base.withSearchQuery("はは").visibleItems.map { it.title })
        assertEquals(listOf("ばば"), base.withSearchQuery("ばば").visibleItems.map { it.title })
    }

    @Test
    fun searchFiltersFiftyPlusItemsAsEachCharacterArrives() {
        val library = buildList {
            for (n in 1..50) {
                val suffix = n.toString().padStart(2, '0')
                add(item(n.toLong(), "Book $suffix", "Author $suffix"))
            }
            add(item(51, "The Glass Orchard", "Ilse Marchetti"))
            add(item(52, "Glasshouse", "A. Writer"))
            add(item(53, "Stained Glass", "B. Writer"))
            add(item(54, "Glass and Ash", "C. Writer"))
            add(item(55, "Glass", "D. Writer"))
            add(item(56, "Salt & Ember", "Yara Benítez"))
            add(item(57, "Café at Dawn", "José Álvarez"))
        }
        var state = LibraryUiState().withLibrary(library, emptyList())
        assertEquals(57, state.items.size)
        assertEquals(57, state.visibleItems.size)

        val steps = listOf(
            "g" to 5,
            "gl" to 5,
            "gla" to 5,
            "glas" to 5,
            "glass" to 5,
            "glass o" to 1,
            "glass or" to 1,
            "glass orch" to 1,
            "zzz" to 0,
        )
        for ((query, expected) in steps) {
            state = state.withSearchQuery(query)
            assertEquals("query \"$query\"", expected, state.visibleItems.size)
        }
        assertEquals(LibraryNoResults.SEARCH, state.noResults)
        assertEquals(library, state.items)

        val recovered = state.withSearchQuery("glass o")
        assertEquals(listOf("The Glass Orchard"), recovered.visibleItems.map { it.title })
        assertNull(recovered.noResults)
        assertEquals(57, recovered.clearSearch().visibleItems.size)
    }

    @Test
    fun searchCombinesWithGroupAndFilters() {
        val state = sampleState()
            .selectGroup(10L)
            .selectFilterKind(LibraryKind.BOOK)
            .withSearchQuery("the")
        assertEquals(
            listOf("The Glass Orchard", "The Longest Monsoon"),
            state.visibleItems.map { it.title },
        )
        assertEquals(
            listOf("The Glass Orchard"),
            state.selectFilterTag("Fantasy").visibleItems.map { it.title },
        )
    }

    @Test
    fun recentlyAddedKeepsIncomingOrder() {
        val state = sampleState()
        assertEquals(LibrarySort.RECENTLY_ADDED, state.sort)
        assertFalse(state.isCustomSort)
        assertEquals(sampleLibrary().map { it.id }, state.visibleItems.map { it.id })
        assertEquals(
            sampleLibrary().map { it.id },
            state.selectSort(LibrarySort.RECENTLY_ADDED).visibleItems.map { it.id },
        )
    }

    @Test
    fun titleSortsRunBothWays() {
        val asc = sampleState().selectSort(LibrarySort.TITLE_ASC)
        assertTrue(asc.isCustomSort)
        assertEquals(
            listOf(
                "Moth & Moon",
                "Nine Tides of Sora",
                "Paper Lanterns",
                "Quiet Harbour",
                "Salt & Ember",
                "Static Garden",
                "The Glass Orchard",
                "The Longest Monsoon",
            ),
            asc.visibleItems.map { it.title },
        )
        val desc = sampleState().selectSort(LibrarySort.TITLE_DESC)
        assertEquals(
            asc.visibleItems.map { it.title }.reversed(),
            desc.visibleItems.map { it.title },
        )
    }

    @Test
    fun titleSortIgnoresCaseAndAccentsWithoutChangingTitles() {
        val library = listOf(
            item(1, "Zebra"),
            item(2, "Éclair"),
            item(3, "Eagle"),
            item(4, "apple"),
        )
        val state = LibraryUiState()
            .withLibrary(library, emptyList())
            .selectSort(LibrarySort.TITLE_ASC)
        assertEquals(
            listOf("apple", "Eagle", "Éclair", "Zebra"),
            state.visibleItems.map { it.title },
        )
    }

    @Test
    fun authorSortPutsUnknownAuthorsLastAndBreaksTiesByTitle() {
        val library = listOf(
            item(1, "Zeta", "Aparna Rao"),
            item(2, "Quiet Harbour", "Mei Lin"),
            item(3, "No Author B", null),
            item(4, "Alpha", "Aparna Rao"),
            item(5, "Salt & Ember", "Yara Benítez"),
            item(6, "No Author A", null),
            item(7, "No Author C", "   "),
        )
        val state = LibraryUiState()
            .withLibrary(library, emptyList())
            .selectSort(LibrarySort.AUTHOR_ASC)
        assertEquals(
            listOf(
                "Alpha",
                "Zeta",
                "Quiet Harbour",
                "Salt & Ember",
                "No Author A",
                "No Author B",
                "No Author C",
            ),
            state.visibleItems.map { it.title },
        )
    }

    @Test
    fun authorSortIgnoresAccents() {
        val library = listOf(
            item(1, "A", "Émile Zola"),
            item(2, "B", "Elena Ford"),
            item(3, "C", null),
        )
        val state = LibraryUiState()
            .withLibrary(library, emptyList())
            .selectSort(LibrarySort.AUTHOR_ASC)
        assertEquals(listOf("B", "A", "C"), state.visibleItems.map { it.title })
    }

    @Test
    fun kindStatusAndTagFiltersNarrowTogether() {
        assertEquals(
            listOf("Nine Tides of Sora", "Paper Lanterns", "Moth & Moon"),
            sampleState().selectFilterKind(LibraryKind.COMIC).visibleItems.map { it.title },
        )
        assertEquals(
            listOf("Static Garden"),
            sampleState().selectFilterKind(LibraryKind.VIDEO).visibleItems.map { it.title },
        )
        assertEquals(
            listOf("The Glass Orchard", "Nine Tides of Sora"),
            sampleState().selectFilterStatus("Reading").visibleItems.map { it.title },
        )
        assertEquals(
            listOf("The Glass Orchard", "Salt & Ember"),
            sampleState().selectFilterTag("Fantasy").visibleItems.map { it.title },
        )
        val combined = sampleState()
            .selectFilterKind(LibraryKind.BOOK)
            .selectFilterTag("Fantasy")
        assertEquals(
            listOf("The Glass Orchard", "Salt & Ember"),
            combined.visibleItems.map { it.title },
        )
        val narrowed = combined.selectFilterStatus("Reading")
        assertEquals(listOf("The Glass Orchard"), narrowed.visibleItems.map { it.title })
        assertEquals(3, narrowed.filter.activeCount)

        val none = sampleState()
            .selectFilterKind(LibraryKind.VIDEO)
            .selectFilterTag("Fantasy")
        assertTrue(none.visibleItems.isEmpty())
        assertEquals(LibraryNoResults.FILTERS, none.noResults)
    }

    @Test
    fun filterOptionsListOnlyPresentValuesSortedIgnoringCaseAndAccents() {
        val state = sampleState()
        assertEquals(listOf("Finished", "On hold", "Reading"), state.statusOptions)
        assertEquals(
            listOf("Adventure", "Animation", "Fantasy", "Sci-fi", "Slice of life", "Slow burn"),
            state.tagOptions,
        )

        val library = listOf(
            item(1, "One", null, tags = listOf("Éclair", "Edgar", "Éclair", " ")),
            item(2, "Two", null, tags = listOf("zebra")),
        )
        val accented = LibraryUiState().withLibrary(library, emptyList())
        assertEquals(listOf("Éclair", "Edgar", "zebra"), accented.tagOptions)
        assertEquals("Éclair", accented.tagOptions.first())
        assertTrue(accented.statusOptions.isEmpty())
    }

    @Test
    fun filterSelectionTogglesButNeverKeepsUnknownValues() {
        var state = sampleState().selectFilterKind(LibraryKind.BOOK)
        assertEquals(LibraryKind.BOOK, state.filter.kind)
        assertTrue(state.filter.isActive)
        assertEquals(1, state.filter.activeCount)

        state = state.selectFilterKind(LibraryKind.BOOK)
        assertNull(state.filter.kind)
        assertFalse(state.filter.isActive)

        state = state.selectFilterKind(LibraryKind.BOOK).selectFilterKind(null)
        assertNull(state.filter.kind)

        state = state
            .selectFilterKind(LibraryKind.COMIC)
            .selectFilterStatus("Reading")
            .selectFilterTag("Fantasy")
        assertEquals(LibraryFilter(LibraryKind.COMIC, "Reading", "Fantasy"), state.filter)
        assertEquals(3, state.filter.activeCount)

        state = state.selectFilterStatus("Reading")
        assertNull(state.filter.status)
        state = state.selectFilterTag("Fantasy")
        assertNull(state.filter.tag)

        state = state.selectFilterStatus("Unknown status")
        assertNull(state.filter.status)
        state = state.selectFilterTag("Unknown tag")
        assertNull(state.filter.tag)

        state = state.selectFilterStatus("  Reading  ")
        assertEquals("Reading", state.filter.status)
        state = state.selectFilterStatus("   ")
        assertNull(state.filter.status)
    }

    @Test
    fun clearFiltersKeepsSearchGroupAndSortWhileClearAllKeepsGroupAndSort() {
        val base = sampleState()
            .selectGroup(10L)
            .withSearchQuery("glass")
            .selectSort(LibrarySort.TITLE_ASC)
            .selectFilterKind(LibraryKind.BOOK)
            .selectFilterStatus("Reading")
            .selectFilterTag("Fantasy")
        val clearedFilters = base.clearFilters()
        assertEquals(LibraryFilter(), clearedFilters.filter)
        assertEquals("glass", clearedFilters.searchQuery)
        assertEquals(10L, clearedFilters.selectedGroupId)
        assertEquals(LibrarySort.TITLE_ASC, clearedFilters.sort)
        assertEquals(listOf("The Glass Orchard"), clearedFilters.visibleItems.map { it.title })

        val clearedAll = clearedFilters.clearSearchAndFilters()
        assertEquals("", clearedAll.searchQuery)
        assertEquals(LibraryFilter(), clearedAll.filter)
        assertEquals(10L, clearedAll.selectedGroupId)
        assertEquals(LibrarySort.TITLE_ASC, clearedAll.sort)
        assertEquals(4, clearedAll.visibleItems.size)

        val clearedSearch = base.clearSearch()
        assertEquals("", clearedSearch.searchQuery)
        assertEquals(base.filter, clearedSearch.filter)
        assertEquals(base.sort, clearedSearch.sort)
    }

    @Test
    fun refreshedLibraryPrunesStaleGroupStatusAndTag() {
        val base = sampleState()
            .selectGroup(11L)
            .withSearchQuery("the")
            .selectFilterKind(LibraryKind.COMIC)
            .selectFilterStatus("Reading")
            .selectFilterTag("Adventure")
        val remaining = listOf(
            item(1, "The Glass Orchard", "Ilse Marchetti", LibraryKind.BOOK, novels, "Finished", listOf("Fantasy")),
        )
        val state = base.withLibrary(remaining, listOf(LibraryGroupUi(10L, "Novels", 1)))
        assertNull(state.selectedGroupId)
        assertEquals(LibraryKind.COMIC, state.filter.kind)
        assertNull(state.filter.status)
        assertNull(state.filter.tag)
        assertEquals("the", state.searchQuery)
    }

    @Test
    fun emptyLibraryResetsSearchFiltersAndSheetsButKeepsSavedSort() {
        val base = sampleState()
            .selectGroup(10L)
            .withSearchQuery("glass")
            .selectSort(LibrarySort.TITLE_ASC)
            .selectFilterKind(LibraryKind.BOOK)
            .openFilterSheet()
        val empty = base.withLibrary(emptyList(), emptyList())
        assertTrue(empty.items.isEmpty())
        assertEquals("", empty.searchQuery)
        assertEquals(LibraryFilter(), empty.filter)
        assertNull(empty.selectedGroupId)
        assertFalse(empty.showSortSheet)
        assertFalse(empty.showFilterSheet)
        assertEquals(LibrarySort.TITLE_ASC, empty.sort)
    }

    @Test
    fun noResultsDistinguishesSearchFiltersAndBoth() {
        val bySearch = sampleState().withSearchQuery("zzz")
        assertTrue(bySearch.visibleItems.isEmpty())
        assertEquals(LibraryNoResults.SEARCH, bySearch.noResults)

        val byFilters = sampleState()
            .selectFilterKind(LibraryKind.VIDEO)
            .selectFilterStatus("Reading")
        assertTrue(byFilters.visibleItems.isEmpty())
        assertEquals(LibraryNoResults.FILTERS, byFilters.noResults)

        val byWhitespaceAndFilters = sampleState()
            .withSearchQuery("   ")
            .selectFilterKind(LibraryKind.VIDEO)
            .selectFilterStatus("Reading")
        assertEquals(LibraryNoResults.FILTERS, byWhitespaceAndFilters.noResults)

        val byBoth = bySearch.selectFilterKind(LibraryKind.BOOK)
        assertTrue(byBoth.visibleItems.isEmpty())
        assertEquals(LibraryNoResults.SEARCH_AND_FILTERS, byBoth.noResults)
        assertNull(byBoth.clearSearchAndFilters().noResults)

        assertNull(sampleState().noResults)
        assertNull(sampleState().withSearchQuery("glass").noResults)
        assertNull(LibraryUiState().noResults)
    }

    @Test
    fun sortAndFilterSheetsOpenCloseAndApply() {
        val state = sampleState()
        assertFalse(state.showSortSheet)
        assertFalse(state.showFilterSheet)

        val sortOpen = state.openSortSheet()
        assertTrue(sortOpen.showSortSheet)
        assertFalse(sortOpen.showFilterSheet)
        val closedSort = sortOpen.closeSortSheet()
        assertFalse(closedSort.showSortSheet)
        assertEquals(LibrarySort.RECENTLY_ADDED, closedSort.sort)

        val pickedSort = sortOpen.selectSort(LibrarySort.AUTHOR_ASC)
        assertEquals(LibrarySort.AUTHOR_ASC, pickedSort.sort)
        assertFalse(pickedSort.showSortSheet)

        val filterOpen = state.openFilterSheet()
        assertTrue(filterOpen.showFilterSheet)
        assertFalse(filterOpen.showSortSheet)
        val pickedFilter = filterOpen.selectFilterTag("Fantasy")
        assertTrue(pickedFilter.showFilterSheet)
        assertEquals("Fantasy", pickedFilter.filter.tag)
        val closedFilter = pickedFilter.closeFilterSheet()
        assertFalse(closedFilter.showFilterSheet)
        assertEquals("Fantasy", closedFilter.filter.tag)
        assertEquals(LibrarySort.RECENTLY_ADDED, closedFilter.sort)
    }
}
