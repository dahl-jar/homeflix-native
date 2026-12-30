package app.homeflix.tv.feature.search

import app.homeflix.tv.feature.search.requests.SearchContract
import app.homeflix.tv.feature.search.requests.mediaItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SearchStatusMessageTest {
    @Test
    fun `should explain empty completed search`() {
        assertEquals(
            "No films or series found. Try another search.",
            searchStatusMessage(SearchUiState(status = SearchStatus.Ready)),
        )
    }

    @Test
    fun `should explain failed search`() {
        assertEquals(
            "Search is unavailable. Try again.",
            searchStatusMessage(SearchUiState(status = SearchStatus.Error)),
        )
    }

    @Test
    fun `should explain partial results on failure`() {
        val state =
            SearchUiState(status = SearchStatus.Error, results = SearchContract.merge(listOf(mediaItem("one")), null))

        assertEquals("Some results could not be loaded. Showing library results.", searchStatusMessage(state))
    }

    @Test
    fun `should omit empty message before completion`() {
        for (status in listOf(
            SearchStatus.Idle,
            SearchStatus.Debouncing,
            SearchStatus.Loading,
            SearchStatus.LibraryReady,
        )) {
            assertNull(searchStatusMessage(SearchUiState(status = status)))
        }
    }

    @Test
    fun `should omit message when results are ready`() {
        val state =
            SearchUiState(status = SearchStatus.Ready, results = SearchContract.merge(listOf(mediaItem("one")), null))

        assertNull(searchStatusMessage(state))
    }
}
