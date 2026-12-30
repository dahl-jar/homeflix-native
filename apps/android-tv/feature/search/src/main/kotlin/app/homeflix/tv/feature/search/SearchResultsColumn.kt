package app.homeflix.tv.feature.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.core.designsystem.TvFocusSurface
import app.homeflix.tv.core.designsystem.TvPosterRail
import app.homeflix.tv.core.designsystem.TvSkeletonRail

@Composable
internal fun SearchResultsColumn(
    session: SearchSession,
    restore: String?,
    onMediaSelected: (MediaItem) -> Unit,
    firstCardFocusRequester: FocusRequester,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = session.results
    val popular = session.popular
    Column(
        verticalArrangement = Arrangement.spacedBy(RAIL_SPACING),
        modifier = modifier.verticalScroll(session.vertical),
    ) {
        searchStatusMessage(state)?.let { message ->
            Text(text = message, color = HomeflixColors.Muted)
        }
        if (state.status == SearchStatus.Error) {
            TvFocusSurface(contentDescription = "Retry search", onClick = onRetry) {
                Text(text = "Try again", modifier = Modifier.padding(12.dp))
            }
        }
        when (state.status) {
            SearchStatus.Idle ->
                if (popular.isNotEmpty()) {
                    TvPosterRail(
                        title = POPULAR_TITLE,
                        items = popular,
                        listState = session.movies,
                        restoreId = restore,
                        onMediaSelected = onMediaSelected,
                        showTitles = true,
                        firstCardFocusRequester = firstCardFocusRequester,
                    )
                }

            SearchStatus.Debouncing, SearchStatus.Loading -> {
                TvSkeletonRail(title = MOVIES_TITLE, contentDescription = MOVIES_SEARCHING)
                TvSkeletonRail(title = SERIES_TITLE, contentDescription = SERIES_SEARCHING)
            }

            SearchStatus.LibraryReady, SearchStatus.Ready, SearchStatus.Error ->
                TypeRails(session, restore, onMediaSelected, firstCardFocusRequester)
        }
    }
}

@Composable
private fun TypeRails(
    session: SearchSession,
    restore: String?,
    onMediaSelected: (MediaItem) -> Unit,
    firstCardFocusRequester: FocusRequester,
) {
    val movies = session.results.results.movies
    val series = session.results.results.series
    if (movies.isNotEmpty()) {
        TvPosterRail(
            title = MOVIES_TITLE,
            items = movies,
            listState = session.movies,
            restoreId = restore,
            onMediaSelected = onMediaSelected,
            showTitles = true,
            firstCardFocusRequester = firstCardFocusRequester,
        )
    }
    if (series.isNotEmpty()) {
        TvPosterRail(
            title = SERIES_TITLE,
            items = series,
            listState = session.series,
            restoreId = restore,
            onMediaSelected = onMediaSelected,
            showTitles = true,
            firstCardFocusRequester = firstCardFocusRequester.takeIf { movies.isEmpty() },
        )
    }
}

private const val POPULAR_TITLE = "Popular on Homeflix"
private const val MOVIES_TITLE = "Movies"
private const val SERIES_TITLE = "Series"
private const val MOVIES_SEARCHING = "Searching movies"
private const val SERIES_SEARCHING = "Searching series"
private val RAIL_SPACING = 20.dp
