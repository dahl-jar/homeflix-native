package app.homeflix.tv.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Text
import app.homeflix.tv.core.catalog.MediaItem

@Composable
fun TvPosterRail(
    title: String,
    items: List<MediaItem>,
    onMediaSelected: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    showTitles: Boolean = false,
    firstCardFocusRequester: FocusRequester? = null,
    listState: LazyListState = rememberLazyListState(),
    restoreId: String? = null,
) {
    val restoreFocus = remember { FocusRequester() }
    var restoring by remember { mutableStateOf(items.any { it.id == restoreId }) }
    var hasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(items.firstOrNull()?.id) {
        if (!restoring && !hasFocus) listState.scrollToItem(0)
    }
    Column(modifier = modifier) {
        TvRailTitle(title)
        Spacer(Modifier.height(TvPosterRailStyle.TitleSpacing))
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(TvPosterRailStyle.FocusGutter),
            horizontalArrangement = Arrangement.spacedBy(TvPosterRailStyle.CardSpacing),
            modifier =
                Modifier
                    .railFocusOutset(TvPosterRailStyle.FocusGutter)
                    .onFocusChanged { hasFocus = it.hasFocus }
                    .focusRestorer(),
        ) {
            itemsIndexed(
                items = items,
                key = { _, item -> item.id },
            ) { index, item ->
                if (restoring && item.id == restoreId) {
                    LaunchedEffect(Unit) {
                        restoreFocus.requestFocus()
                        restoring = false
                    }
                }
                TvPosterRailCard(
                    item = item,
                    showTitle = showTitles,
                    onClick = { onMediaSelected(item) },
                    modifier =
                        if (restoring && item.id == restoreId) {
                            Modifier.focusRequester(restoreFocus)
                        } else if (index == 0 && firstCardFocusRequester != null) {
                            Modifier.focusRequester(firstCardFocusRequester)
                        } else {
                            Modifier
                        },
                )
            }
        }
    }
}

@Composable
fun TvRailTitle(title: String) {
    Text(
        text = title,
        color = HomeflixColors.OnBackground,
        fontSize = TvPosterRailStyle.TitleFontSize,
        fontWeight = FontWeight.SemiBold,
    )
}

fun Modifier.railFocusOutset(gutter: Dp): Modifier =
    layout { measurable, constraints ->
        val extra = (gutter * 2).roundToPx()
        val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + extra))
        layout(constraints.maxWidth, placeable.height) {
            placeable.place(-extra / 2, 0)
        }
    }

@Composable
private fun TvPosterRailCard(
    item: MediaItem,
    showTitle: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier = Modifier.width(TvPosterRailStyle.CardWidth)) {
        TvMediaCard(
            imageUrl = item.primaryImageUrl ?: item.backdropImageUrl,
            playedPercentage = item.playedPercentage,
            contentDescription = "${item.name} card",
            onClick = onClick,
            modifier =
                modifier
                    .size(TvPosterRailStyle.CardWidth, TvPosterRailStyle.CardHeight)
                    .zIndex(1f),
        )
        if (showTitle) {
            Spacer(Modifier.height(TvPosterRailStyle.CaptionSpacing))
            Text(
                text = item.name,
                color = HomeflixColors.Muted,
                fontSize = TvPosterRailStyle.CaptionFontSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

object TvPosterRailStyle {
    val CardWidth = 108.dp
    val CardHeight = 162.dp
    val CardSpacing = 14.dp
    val FocusGutter = 12.dp
    val TitleSpacing = 10.dp
    val CaptionSpacing = 6.dp
    val TitleFontSize = 17.sp
    val CaptionFontSize = 12.sp
    const val SKELETON_CARDS = 7
}
