package app.homeflix.tv.feature.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Text
import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.core.designsystem.TvMediaCard

private val POSTER_CARD_WIDTH = 108.dp
private val POSTER_CARD_HEIGHT = 162.dp

internal data class HomeRailFocus(
    val firstCard: FocusRequester,
    val entry: FocusRequester,
    val navigation: FocusRequester,
    val profile: FocusRequester,
)

private fun cardFocusModifier(
    index: Int,
    target: Int,
    railFocus: HomeRailFocus,
): Modifier {
    val base = Modifier.focusProperties { up = railFocus.profile }
    val shared = if (index == target) base.focusRequester(railFocus.firstCard) else base
    return if (index == 0) {
        shared
            .focusProperties { left = railFocus.navigation }
    } else {
        shared
    }
}

@Composable
internal fun HomeMediaRail(
    rail: HomeRail,
    railFocus: HomeRailFocus,
    selectedId: String?,
    takesFocus: Boolean,
    onFocused: (MediaItem) -> Unit,
    onMediaSelected: (String) -> Unit,
) {
    val target = remember(rail) { rail.items.indexOfFirst { it.id == selectedId }.coerceAtLeast(0) }
    val listState = remember(rail) { LazyListState(target) }
    var restoring by remember(rail) { mutableStateOf(takesFocus) }
    Column(modifier = Modifier.height(RAIL_SLOT_HEIGHT)) {
        Text(
            text = rail.title,
            color = HomeflixColors.OnBackground,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = HOME_HORIZONTAL_PADDING),
        )
        Spacer(Modifier.height(10.dp))
        HomeHorizontalFocusPositioning(startOffset = HOME_HORIZONTAL_PADDING - HOME_NAV_GUTTER) {
            LazyRow(
                state = listState,
                contentPadding =
                    PaddingValues(
                        start = HOME_HORIZONTAL_PADDING - HOME_NAV_GUTTER,
                        end = HOME_HORIZONTAL_PADDING,
                    ),
                horizontalArrangement =
                    androidx.compose.foundation.layout.Arrangement
                        .spacedBy(14.dp),
                modifier =
                    Modifier
                        .padding(start = HOME_NAV_GUTTER)
                        .focusRestorer(),
            ) {
                itemsIndexed(
                    items = rail.items,
                    key = { _, item -> item.id },
                ) { index, item ->
                    if (restoring && index == target) {
                        LaunchedEffect(rail) {
                            railFocus.firstCard.requestFocus()
                            restoring = false
                        }
                    }
                    MediaCard(
                        item = item,
                        imageUrl = HomePolicy.cardImageUrl(rail.id, item),
                        onFocused = { onFocused(item) },
                        onClick = { onMediaSelected(HomePolicy.selectionId(item)) },
                        modifier = cardFocusModifier(index, target, railFocus),
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaCard(
    item: MediaItem,
    imageUrl: String?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    TvMediaCard(
        imageUrl = imageUrl,
        playedPercentage = item.playedPercentage,
        contentDescription = "${item.name} card",
        onClick = onClick,
        modifier =
            modifier
                .onFocusChanged { focusState ->
                    if (focusState.isFocused) onFocused()
                }.size(POSTER_CARD_WIDTH, POSTER_CARD_HEIGHT)
                .zIndex(1f),
    )
}
