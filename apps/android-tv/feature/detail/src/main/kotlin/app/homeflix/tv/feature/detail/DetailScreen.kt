package app.homeflix.tv.feature.detail

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.homeflix.tv.core.catalog.LibrarySummary
import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.core.designsystem.TvFocusStyle
import app.homeflix.tv.core.designsystem.TvNavProfile
import app.homeflix.tv.core.designsystem.TvNavigationRail
import app.homeflix.tv.core.designsystem.libraryNavEntries
import app.homeflix.tv.core.designsystem.libraryNavRouter
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
fun DetailScreen(
    gateway: DetailGateway,
    userId: String,
    itemId: String,
    profile: TvNavProfile,
    libraries: List<LibrarySummary>,
    onHomeSelected: () -> Unit,
    onLibrarySelected: (LibrarySummary) -> Unit,
    onProfileSelected: () -> Unit,
    onMediaSelected: (String) -> Unit,
    onPlaySelected: (String) -> Unit,
    onRestartSelected: (String) -> Unit = {},
    onSearchSelected: () -> Unit = {},
) {
    var state by remember(gateway, itemId) { mutableStateOf<DetailUiState>(DetailUiState.Loading) }
    var similar by remember(gateway, itemId) { mutableStateOf(emptyList<MediaItem>()) }
    var seasons by remember(gateway, itemId) { mutableStateOf(emptyList<DetailSeason>()) }
    var seasonIndex by remember(gateway, itemId) { mutableIntStateOf(0) }
    var episodes by remember(gateway, itemId) { mutableStateOf(emptyList<MediaItem>()) }
    var retryToken by remember(gateway, itemId) { mutableIntStateOf(0) }

    LaunchedEffect(gateway, itemId, retryToken) {
        state = DetailUiState.Loading
        coroutineScope {
            launch { similar = optionalList { gateway.fetchSimilar(userId, itemId) } }
            state =
                try {
                    DetailUiState.Content(gateway.fetchDetail(userId, itemId))
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    DetailUiState.Error
                }
        }
    }

    LaunchedEffect(state) {
        val content = state as? DetailUiState.Content
        if (content != null && content.value.item.type == SERIES_TYPE) {
            seasons = optionalList { gateway.fetchSeasons(userId, itemId) }
            seasonIndex = defaultSeasonIndex(seasons)
        }
    }

    LaunchedEffect(seasons, seasonIndex) {
        val season = seasons.getOrNull(seasonIndex)
        if (season != null) {
            episodes = optionalList { gateway.fetchEpisodes(userId, itemId, season.id) }
        }
    }

    DetailStateViews(
        state = state,
        similar = similar,
        seasons = seasons,
        seasonIndex = seasonIndex,
        episodes = episodes,
        onRetry = { retryToken += 1 },
        onSeasonSelected = { index -> seasonIndex = index },
        onMediaSelected = onMediaSelected,
        onPlaySelected = onPlaySelected,
        onRestartSelected = onRestartSelected,
        profile = profile,
        libraries = libraries,
        onHomeSelected = onHomeSelected,
        onLibrarySelected = onLibrarySelected,
        onProfileSelected = onProfileSelected,
        onSearchSelected = onSearchSelected,
    )
}

@Composable
private fun DetailStateViews(
    state: DetailUiState,
    similar: List<MediaItem>,
    seasons: List<DetailSeason>,
    seasonIndex: Int,
    episodes: List<MediaItem>,
    onRetry: () -> Unit,
    onSeasonSelected: (Int) -> Unit,
    onMediaSelected: (String) -> Unit,
    onPlaySelected: (String) -> Unit,
    onRestartSelected: (String) -> Unit,
    profile: TvNavProfile,
    libraries: List<LibrarySummary>,
    onHomeSelected: () -> Unit,
    onLibrarySelected: (LibrarySummary) -> Unit,
    onProfileSelected: () -> Unit,
    onSearchSelected: () -> Unit,
) {
    val contentFocusRequester = remember { FocusRequester() }

    Box(modifier = Modifier.fillMaxSize()) {
        when (state) {
            DetailUiState.Loading -> DetailSkeleton()
            DetailUiState.Error ->
                DetailError(
                    retryFocusRequester = contentFocusRequester,
                    onRetry = onRetry,
                )
            is DetailUiState.Content ->
                DetailContentScaffold(
                    DetailPage(
                        content = state.value,
                        similar = similar,
                        seasons = seasons,
                        seasonIndex = seasonIndex,
                        episodes = episodes,
                        actions =
                            DetailPageActions(
                                contentFocusRequester = contentFocusRequester,
                                onSeasonSelected = onSeasonSelected,
                                onMediaSelected = onMediaSelected,
                                onPlaySelected = onPlaySelected,
                                onRestartSelected = onRestartSelected,
                            ),
                    ),
                )
        }
        TvNavigationRail(
            profile = profile,
            entries = libraryNavEntries(libraries),
            contentFocusRequester = contentFocusRequester,
            onEntrySelected = libraryNavRouter(libraries, onHomeSelected, onLibrarySelected, onSearchSelected),
            onProfileSelected = onProfileSelected,
            modifier = Modifier.align(Alignment.TopStart),
        )
    }
}

private class DetailPage(
    val content: DetailContent,
    val similar: List<MediaItem>,
    val seasons: List<DetailSeason>,
    val seasonIndex: Int,
    val episodes: List<MediaItem>,
    val actions: DetailPageActions,
)

private class DetailPageActions(
    val contentFocusRequester: FocusRequester,
    val onSeasonSelected: (Int) -> Unit,
    val onMediaSelected: (String) -> Unit,
    val onPlaySelected: (String) -> Unit,
    val onRestartSelected: (String) -> Unit,
)

@Composable
private fun DetailContentScaffold(page: DetailPage) {
    LaunchedEffect(page.content) {
        page.actions.contentFocusRequester.requestFocus()
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(HomeflixColors.Background),
    ) {
        DetailBackdrop(page.content.item.backdropImageUrl)
        DetailSections(page)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailSections(page: DetailPage) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val edgeMargin = with(LocalDensity.current) { FOCUS_EDGE_MARGIN.toPx() }
    val spec = remember(edgeMargin) { VisibleOnlyBringIntoViewSpec(edgeMargin) }

    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        DetailSectionsList(page = page, listState = listState, scope = scope)
    }
}

@OptIn(ExperimentalFoundationApi::class)
private class VisibleOnlyBringIntoViewSpec(
    private val edgeMargin: Float,
) : BringIntoViewSpec {
    override val scrollAnimationSpec: AnimationSpec<Float> =
        tween(TvFocusStyle.FOCUS_MOTION_MILLIS, easing = FastOutSlowInEasing)

    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float = DetailScrollPolicy.scrollDistance(offset, size, containerSize, edgeMargin)
}

@Composable
private fun DetailSectionsList(
    page: DetailPage,
    listState: LazyListState,
    scope: CoroutineScope,
) {
    LazyColumn(
        state = listState,
        contentPadding =
            PaddingValues(
                start = CONTENT_START_PADDING,
                end = CONTENT_END_PADDING,
                bottom = CONTENT_BOTTOM_PADDING,
            ),
        modifier =
            Modifier
                .fillMaxSize()
                .focusRequester(page.actions.contentFocusRequester)
                .focusRestorer()
                .focusGroup(),
    ) {
        item(key = "summary") {
            Spacer(Modifier.height(SUMMARY_TOP_SPACING))
            DetailSummary(
                content = page.content,
                onPlaySelected = page.actions.onPlaySelected,
                onRestartSelected = page.actions.onRestartSelected,
                onPlayFocused = {
                    scope.launch { listState.animateScrollToItem(0) }
                },
            )
        }
        if (page.seasons.isNotEmpty()) {
            item(key = "seasons") {
                Spacer(Modifier.height(SECTION_SPACING))
                DetailSeasonsRow(
                    seasons = page.seasons,
                    seasonIndex = page.seasonIndex,
                    episodes = page.episodes,
                    onSeasonSelected = page.actions.onSeasonSelected,
                    onEpisodeSelected = page.actions.onPlaySelected,
                )
            }
        }
        if (page.similar.isNotEmpty()) {
            item(key = "similar") {
                Spacer(Modifier.height(SECTION_SPACING))
                DetailPosterRail(
                    title = "More Like This",
                    items = page.similar,
                    onMediaSelected = page.actions.onMediaSelected,
                )
            }
        }
        if (page.content.cast.isNotEmpty()) {
            item(key = "cast") {
                Spacer(Modifier.height(SECTION_SPACING))
                DetailCastRow(cast = page.content.cast)
            }
        }
    }
}

@Composable
private fun DetailBackdrop(backdropUrl: String?) {
    if (backdropUrl != null) {
        AsyncImage(
            model = backdropUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to HomeflixColors.Background.copy(alpha = LEFT_SCRIM_ALPHA),
                        LEFT_SCRIM_STOP to Color.Transparent,
                    ),
                ),
    )
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        BOTTOM_SCRIM_START to Color.Transparent,
                        1f to HomeflixColors.Background.copy(alpha = BOTTOM_SCRIM_ALPHA),
                    ),
                ),
    )
}

@Composable
private fun DetailError(
    retryFocusRequester: FocusRequester,
    onRetry: () -> Unit,
) {
    LaunchedEffect(Unit) {
        retryFocusRequester.requestFocus()
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .fillMaxSize()
                .background(HomeflixColors.Background),
    ) {
        Text(
            text = "Can’t load this title.",
            color = HomeflixColors.OnBackground,
            fontSize = ERROR_FONT_SIZE,
            modifier = Modifier.padding(bottom = ERROR_TEXT_SPACING),
        )
        DetailRetryButton(
            onRetry = onRetry,
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .padding(top = ERROR_TEXT_SPACING)
                    .focusRequester(retryFocusRequester),
        )
    }
}

private suspend fun <T> optionalList(block: suspend () -> List<T>): List<T> =
    try {
        block()
    } catch (failure: CancellationException) {
        throw failure
    } catch (_: Exception) {
        emptyList()
    }

private const val SERIES_TYPE = "Series"
private const val LEFT_SCRIM_ALPHA = 0.92f
private const val LEFT_SCRIM_STOP = 0.6f
private const val BOTTOM_SCRIM_START = 0.6f
private const val BOTTOM_SCRIM_ALPHA = 0.85f
private val CONTENT_START_PADDING = 72.dp
private val CONTENT_END_PADDING = 48.dp
private val CONTENT_BOTTOM_PADDING = 44.dp
private val FOCUS_EDGE_MARGIN = 64.dp
private val SUMMARY_TOP_SPACING = 180.dp
private val SECTION_SPACING = 28.dp
private val ERROR_TEXT_SPACING = 40.dp
private val ERROR_FONT_SIZE = 20.sp
