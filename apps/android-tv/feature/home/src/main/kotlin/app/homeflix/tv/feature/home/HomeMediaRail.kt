package app.homeflix.tv.feature.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Text
import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.core.designsystem.TvMediaCard

private val LANDSCAPE_CARD_WIDTH = 180.dp
private val LANDSCAPE_CARD_HEIGHT = 101.dp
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
    railFocus: HomeRailFocus?,
): Modifier {
    if (railFocus == null) return Modifier
    val shared = Modifier.focusProperties { up = railFocus.profile }
    return if (index == 0) {
        shared
            .focusProperties { left = railFocus.navigation }
            .focusRequester(railFocus.firstCard)
    } else {
        shared
    }
}

@Composable
internal fun HomeMediaRail(
    rail: HomeRail,
    railFocus: HomeRailFocus?,
    onFocused: (MediaItem) -> Unit,
    onMediaSelected: (String) -> Unit,
) {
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
                    MediaCard(
                        item = item,
                        imageUrl = HomePolicy.cardImageUrl(rail.id, item),
                        dimensions = cardDimensions(rail.variant),
                        onFocused = { onFocused(item) },
                        onClick = { onMediaSelected(HomePolicy.selectionId(item)) },
                        modifier = cardFocusModifier(index, railFocus),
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
    dimensions: CardDimensions,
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
                }.size(dimensions.width, dimensions.height)
                .zIndex(1f),
    )
}

private data class CardDimensions(
    val width: Dp,
    val height: Dp,
)

private fun cardDimensions(variant: HomeRailVariant): CardDimensions =
    when (variant) {
        HomeRailVariant.Landscape -> CardDimensions(LANDSCAPE_CARD_WIDTH, LANDSCAPE_CARD_HEIGHT)
        HomeRailVariant.Poster -> CardDimensions(POSTER_CARD_WIDTH, POSTER_CARD_HEIGHT)
    }
