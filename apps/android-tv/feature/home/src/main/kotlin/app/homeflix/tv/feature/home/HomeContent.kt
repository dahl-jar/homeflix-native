package app.homeflix.tv.feature.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import app.homeflix.tv.core.catalog.LibrarySummary
import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.core.designsystem.TvNavProfile
import app.homeflix.tv.core.designsystem.TvNavigationRail
import app.homeflix.tv.core.designsystem.libraryNavEntries
import app.homeflix.tv.core.designsystem.libraryNavRouter
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce

internal val HOME_HORIZONTAL_PADDING = 72.dp
internal val HOME_NAV_GUTTER = 60.dp
internal val RAIL_START = 316.dp
internal val RAIL_SLOT_HEIGHT = 208.dp
private const val HERO_SETTLE_MILLIS = 220L
private const val RAIL_SWAP_MILLIS = 160
private const val FEATURED_RAIL_ID = "featured"

class HomeFocus {
    internal var row: String? = null
    internal var card: String? = null
}

@OptIn(FlowPreview::class)
@Composable
fun HomeCatalog(
    content: HomeContent,
    viewer: HomeViewer,
    onMediaSelected: (String) -> Unit,
    onProfileSelected: () -> Unit,
    libraries: List<LibrarySummary> = emptyList(),
    onLibrarySelected: (LibrarySummary) -> Unit = {},
    onSearchSelected: () -> Unit = {},
    modifier: Modifier = Modifier,
    focus: HomeFocus = remember { HomeFocus() },
) {
    val firstCardFocusRequester = remember { FocusRequester() }
    val railEntryFocusRequester = remember { FocusRequester() }
    val navigationFocusRequester = remember { FocusRequester() }
    val profileFocusRequester = remember { FocusRequester() }
    var focused by remember(content) { mutableStateOf(selectedHero(content, focus)) }
    var hero by remember(content) { mutableStateOf(selectedHero(content, focus)) }

    LaunchedEffect(content) {
        snapshotFlow { focused }
            .debounce(HERO_SETTLE_MILLIS)
            .collect { settled -> hero = settled }
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(HomeflixColors.Background),
    ) {
        HomeHero(item = hero)
        HomeRails(
            content = content,
            focus = focus,
            railFocus =
                HomeRailFocus(
                    firstCard = firstCardFocusRequester,
                    entry = railEntryFocusRequester,
                    navigation = navigationFocusRequester,
                    profile = profileFocusRequester,
                ),
            onFocused = { focused = it },
            onMediaSelected = onMediaSelected,
        )
        TvNavigationRail(
            profile = TvNavProfile(name = viewer.name, avatarUrl = viewer.avatarUrl),
            entries = libraryNavEntries(libraries, homeSelected = true),
            contentFocusRequester = railEntryFocusRequester,
            selectedFocusRequester = navigationFocusRequester,
            profileFocusRequester = profileFocusRequester,
            onEntrySelected =
                libraryNavRouter(
                    libraries = libraries,
                    onHomeSelected = {},
                    onLibrarySelected = onLibrarySelected,
                    onSearchSelected = onSearchSelected,
                ),
            onProfileSelected = onProfileSelected,
            modifier = Modifier.align(Alignment.TopStart),
        )
    }
}

private fun featuredRail(items: List<MediaItem>): HomeRail =
    HomeRail(
        id = FEATURED_RAIL_ID,
        title = "Featured",
        items = items,
    )

private fun railSlots(content: HomeContent): List<HomeRail> =
    buildList {
        HomePolicy.continueRail(content)?.let(::add)
        if (content.featured.isNotEmpty()) add(featuredRail(content.featured))
        addAll(content.rails.filter { rail -> rail.id != HomePolicy.CONTINUE_RAIL_ID })
    }

private fun selectedHero(
    content: HomeContent,
    focus: HomeFocus,
): MediaItem? =
    railSlots(content)
        .firstOrNull { it.id == focus.row }
        ?.items
        ?.firstOrNull { it.id == focus.card }
        ?: HomePolicy.initialHero(content)

private class RailPresence {
    var entered = false
    var left = false
}

private fun railStep(
    event: KeyEvent,
    index: Int,
    lastIndex: Int,
): Int? {
    if (event.type != KeyEventType.KeyDown) return null
    return when (event.key) {
        Key.DirectionDown -> (index + 1).coerceAtMost(lastIndex)
        Key.DirectionUp -> if (index > 0) index - 1 else null
        else -> null
    }
}

@Composable
private fun HomeRails(
    content: HomeContent,
    railFocus: HomeRailFocus,
    focus: HomeFocus,
    onFocused: (MediaItem) -> Unit,
    onMediaSelected: (String) -> Unit,
) {
    val rails = remember(content) { railSlots(content) }
    var index by remember(content) {
        mutableIntStateOf(
            rails
                .indexOfFirst { row ->
                    row.id == focus.row && row.items.any { it.id == focus.card }
                }.coerceAtLeast(0),
        )
    }
    val rail = rails.getOrNull(index) ?: return
    val presence = remember { RailPresence() }
    Box(
        modifier =
            Modifier
                .onFocusChanged {
                    presence.left = presence.entered && !it.hasFocus
                    presence.entered = presence.entered || it.hasFocus
                }.fillMaxWidth()
                .padding(top = RAIL_START)
                .height(RAIL_SLOT_HEIGHT)
                .onKeyEvent { event ->
                    val next = railStep(event, index, rails.lastIndex)
                    if (next != null) index = next
                    next != null
                }.focusRequester(railFocus.entry)
                .focusRestorer()
                .focusGroup(),
    ) {
        AnimatedContent(
            targetState = rail,
            contentKey = HomeRail::id,
            transitionSpec = { fadeIn(tween(RAIL_SWAP_MILLIS)) togetherWith ExitTransition.None },
            label = "homeRail",
        ) { shown ->
            HomeMediaRail(
                rail = shown,
                railFocus = railFocus,
                selectedId = focus.card.takeIf { focus.row == shown.id },
                takesFocus = !presence.left,
                onFocused = { item ->
                    focus.row = shown.id
                    focus.card = item.id
                    onFocused(item)
                },
                onMediaSelected = onMediaSelected,
            )
        }
    }
}
