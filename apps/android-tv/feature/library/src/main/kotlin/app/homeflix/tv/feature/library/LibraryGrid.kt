package app.homeflix.tv.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.designsystem.TvMediaCard

private const val GRID_COLUMNS = 7
private const val POSTER_ASPECT_RATIO = 2f / 3f
private val CARD_SPACING = 14.dp

@Composable
internal fun LibraryGrid(
    items: List<MediaItem>,
    gridState: LazyGridState,
    restore: String?,
    contentPadding: PaddingValues,
    onMediaSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pending by remember(gridState, restore) { mutableStateOf(restore) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(GRID_COLUMNS),
        state = gridState,
        horizontalArrangement = Arrangement.spacedBy(CARD_SPACING),
        verticalArrangement = Arrangement.spacedBy(CARD_SPACING),
        contentPadding = contentPadding,
        modifier = modifier,
    ) {
        items(
            items = items,
            key = MediaItem::id,
        ) { item ->
            LibraryCard(
                item = item,
                restore = pending == item.id,
                onRestored = { pending = null },
                onClick = { onMediaSelected(item.id) },
            )
        }
    }
}

@Composable
private fun LibraryCard(
    item: MediaItem,
    restore: Boolean,
    onRestored: () -> Unit,
    onClick: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    if (restore) {
        LaunchedEffect(Unit) {
            focus.requestFocus()
            onRestored()
        }
    }
    TvMediaCard(
        imageUrl = item.primaryImageUrl ?: item.backdropImageUrl,
        playedPercentage = item.playedPercentage,
        contentDescription = "${item.name} card",
        onClick = onClick,
        modifier =
            Modifier
                .focusRequester(focus)
                .aspectRatio(POSTER_ASPECT_RATIO)
                .zIndex(1f),
    )
}
