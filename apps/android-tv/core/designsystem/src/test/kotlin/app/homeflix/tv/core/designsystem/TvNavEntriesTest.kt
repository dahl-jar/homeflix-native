package app.homeflix.tv.core.designsystem

import app.homeflix.tv.core.catalog.LibrarySummary
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TvNavEntriesTest {
    @Test
    fun `should list search before home`() {
        val entries = libraryNavEntries(listOf(LibrarySummary("movies", "Movies", "movies")))

        assertEquals(listOf(TV_NAV_SEARCH_ENTRY_ID, TV_NAV_HOME_ENTRY_ID, "movies"), entries.map(TvNavEntry::id))
    }

    @Test
    fun `should route search entry`() {
        var searchSelected = false
        val route =
            libraryNavRouter(
                libraries = emptyList(),
                onHomeSelected = {},
                onLibrarySelected = {},
                onSearchSelected = { searchSelected = true },
            )

        route(TV_NAV_SEARCH_ENTRY_ID)

        assertTrue(searchSelected)
    }
}
