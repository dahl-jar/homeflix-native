package app.homeflix.tv.feature.library

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class LibrarySession {
    internal var selection by mutableStateOf(LibraryFilterSelection())
    internal var pager by mutableStateOf(LibraryPager())
    internal var state by mutableStateOf<LibraryUiState>(LibraryUiState.Loading)
    internal val grid = LazyGridState()
    internal var selectedId: String? = null

    internal fun show(loaded: LibraryUiState) {
        if (loaded is LibraryUiState.Content && loaded.items.none { it.id == selectedId }) selectedId = null
        state = loaded
    }

    internal fun reload(filters: LibraryFilterSelection) {
        selection = filters
        pager = LibraryPager()
        state = LibraryUiState.Loading
        selectedId = null
    }
}
