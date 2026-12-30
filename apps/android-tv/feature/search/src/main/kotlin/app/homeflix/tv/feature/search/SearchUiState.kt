package app.homeflix.tv.feature.search

import app.homeflix.tv.feature.search.requests.SearchResults

enum class SearchStatus {
    Idle,
    Debouncing,
    Loading,
    LibraryReady,
    Ready,
    Error,
}

data class SearchUiState(
    val query: String = "",
    val status: SearchStatus = SearchStatus.Idle,
    val results: SearchResults = SearchResults.Empty,
)

internal fun searchStatusMessage(state: SearchUiState): String? =
    when {
        state.status == SearchStatus.Error && state.results.items.isNotEmpty() ->
            "Some results could not be loaded. Showing library results."
        state.status == SearchStatus.Error -> "Search is unavailable. Try again."
        state.status == SearchStatus.Ready && state.results.items.isEmpty() ->
            "No films or series found. Try another search."
        else -> null
    }
