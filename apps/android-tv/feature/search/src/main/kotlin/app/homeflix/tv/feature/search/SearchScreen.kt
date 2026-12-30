package app.homeflix.tv.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import app.homeflix.tv.core.catalog.LibrarySummary
import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.core.designsystem.TvNavProfile
import app.homeflix.tv.core.designsystem.TvNavigationRail
import app.homeflix.tv.core.designsystem.libraryNavEntries
import app.homeflix.tv.core.designsystem.libraryNavRouter

private enum class SelectionState {
    Idle,
    Pending,
    Failed,
}

@Composable
fun SearchScreen(
    gateway: SearchGateway,
    userId: String,
    profile: TvNavProfile,
    libraries: List<LibrarySummary>,
    onHomeSelected: () -> Unit,
    onLibrarySelected: (LibrarySummary) -> Unit,
    onProfileSelected: () -> Unit,
    onMediaSelected: (String) -> Unit,
    debounceMillis: Long = DEBOUNCE_MILLIS,
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var state by remember { mutableStateOf(SearchUiState()) }
    var popular by remember { mutableStateOf(emptyList<MediaItem>()) }
    var selection by remember { mutableStateOf(SelectionState.Idle) }
    val controller =
        remember(gateway, userId, debounceMillis) {
            SearchController(scope, gateway, userId, onState = { state = it }, delayMillis = debounceMillis)
        }
    val focus = remember { SearchFocus(content = FocusRequester(), firstCard = FocusRequester()) }

    DisposableEffect(controller) {
        onDispose { controller.dispose() }
    }
    LaunchedEffect(Unit) {
        focus.content.requestFocus()
    }
    LaunchedEffect(gateway, userId) {
        popular = attempt { gateway.fetchPopular(userId) }.orEmpty()
    }

    SearchScaffold(
        query = query,
        state = state,
        popular = popular,
        selection = selection,
        focus = focus,
        onQueryChange = { changed ->
            query = changed
            selection = SelectionState.Idle
            controller.onQuery(changed)
        },
        onItemSelected = { item ->
            if (state.results.isInLibrary(item) || state.status == SearchStatus.Idle) {
                onMediaSelected(item.id)
            } else if (selection != SelectionState.Pending) {
                selection = SelectionState.Pending
                controller.select(item.id) { canonicalId ->
                    selection = if (canonicalId == null) SelectionState.Failed else SelectionState.Idle
                    canonicalId?.let(onMediaSelected)
                }
            }
        },
        rail = {
            TvNavigationRail(
                profile = profile,
                entries = libraryNavEntries(libraries, searchSelected = true),
                contentFocusRequester = focus.content,
                onEntrySelected = libraryNavRouter(libraries, onHomeSelected, onLibrarySelected),
                onProfileSelected = onProfileSelected,
                modifier = Modifier.align(Alignment.TopStart),
            )
        },
    )
}

private class SearchFocus(
    val content: FocusRequester,
    val firstCard: FocusRequester,
)

@Composable
private fun SearchScaffold(
    query: String,
    state: SearchUiState,
    popular: List<MediaItem>,
    selection: SelectionState,
    focus: SearchFocus,
    onQueryChange: (String) -> Unit,
    onItemSelected: (MediaItem) -> Unit,
    rail: @Composable BoxScope.() -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current

    DisposableEffect(keyboard) {
        onDispose { keyboard?.hide() }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(HomeflixColors.Background),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(start = CONTENT_START_PADDING, top = CONTENT_TOP_PADDING, end = CONTENT_END_PADDING)
                    .focusRequester(focus.content)
                    .focusRestorer()
                    .focusGroup(),
        ) {
            SearchHeader()
            Spacer(Modifier.height(HEADER_SPACING))
            SearchField(
                query = query,
                onQueryChange = onQueryChange,
                onSearchAction = {
                    keyboard?.hide()
                    runCatching { focus.firstCard.requestFocus() }
                },
            )
            if (selection == SelectionState.Failed) {
                Spacer(Modifier.height(ERROR_SPACING))
                SelectionError()
            }
            Spacer(Modifier.height(FIELD_SPACING))
            SearchResultsColumn(
                state = state,
                popular = popular,
                onRetry = { onQueryChange(query) },
                onMediaSelected = onItemSelected,
                firstCardFocusRequester = focus.firstCard,
            )
        }
        rail()
        if (selection == SelectionState.Pending) {
            SelectionOverlay()
        }
    }
}

private val CONTENT_START_PADDING = 100.dp
private val CONTENT_END_PADDING = 48.dp
private val CONTENT_TOP_PADDING = 32.dp
private val HEADER_SPACING = 12.dp
private val ERROR_SPACING = 10.dp
private val FIELD_SPACING = 20.dp
