package app.homeflix.tv.feature.search.requests

import app.homeflix.tv.core.catalog.MediaItem

private const val MOVIE_TYPE = "Movie"
private const val SERIES_TYPE = "Series"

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
