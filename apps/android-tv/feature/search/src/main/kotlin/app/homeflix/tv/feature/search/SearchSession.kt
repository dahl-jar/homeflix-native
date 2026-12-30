package app.homeflix.tv.feature.search

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.homeflix.tv.core.catalog.MediaItem

class SearchSession {
    internal var results by mutableStateOf(SearchUiState())
    internal var popular by mutableStateOf(emptyList<MediaItem>())
    internal var selectedId: String? = null
    internal val vertical = ScrollState(0)
    internal val movies = LazyListState()
    internal val series = LazyListState()
}
