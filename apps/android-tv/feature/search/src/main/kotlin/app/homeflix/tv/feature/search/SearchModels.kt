package app.homeflix.tv.feature.search

import app.homeflix.tv.core.catalog.MediaItem

const val SEARCH_RESULT_LIMIT = 100
private const val MOVIE_TYPE = "Movie"
private const val SERIES_TYPE = "Series"

data class SearchRequest(
    val term: String,
    val localOnly: Boolean,
    val limit: Int = SEARCH_RESULT_LIMIT,
)

data class SearchResults(
    val items: List<MediaItem>,
    val libraryIds: Set<String>,
) {
    val movies: List<MediaItem>
        get() = items.filter { item -> item.type == MOVIE_TYPE }

    val series: List<MediaItem>
        get() = items.filter { item -> item.type == SERIES_TYPE }

    fun isInLibrary(item: MediaItem): Boolean = item.id in libraryIds

    companion object {
        val Empty = SearchResults(items = emptyList(), libraryIds = emptySet())
    }
}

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
