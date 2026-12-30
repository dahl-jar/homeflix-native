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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import app.homeflix.tv.core.catalog.LibrarySummary
import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.core.designsystem.TvNavProfile
import app.homeflix.tv.core.designsystem.TvNavigationRail
import app.homeflix.tv.core.designsystem.libraryNavEntries
import app.homeflix.tv.core.designsystem.libraryNavRouter
import app.homeflix.tv.feature.search.requests.DEBOUNCE_MILLIS
import app.homeflix.tv.feature.search.requests.SearchController
import app.homeflix.tv.feature.search.requests.SearchGateway
import app.homeflix.tv.feature.search.requests.attempt
import kotlinx.coroutines.flow.first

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
    session: SearchSession = remember(userId) { SearchSession() },
) {
    val scope = rememberCoroutineScope()
    var state by session::results
    val restore = remember(session, state.query) { session.selectedId }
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
        if (restore == null) focus.content.requestFocus()
        controller.resume(state)
    }
    LaunchedEffect(gateway, userId) {
        if (session.popular.isEmpty()) session.popular = attempt { gateway.fetchPopular(userId) }.orEmpty()
    }

    SearchScaffold(
        session = session,
        restore = restore,
        selection = selection,
        focus = focus,
        onQueryChange = { changed ->
            session.selectedId = null
            selection = SelectionState.Idle
            controller.onQuery(changed)
        },
        onItemSelected = { item ->
            if (selection == SelectionState.Pending) return@SearchScaffold
            if (state.results.isInLibrary(item) || state.status == SearchStatus.Idle) {
                session.selectedId = item.id
                onMediaSelected(item.id)
            } else {
                selection = SelectionState.Pending
                controller.select(item.id) { canonicalId ->
                    selection = if (canonicalId == null) SelectionState.Failed else SelectionState.Idle
                    if (canonicalId != null) {
                        session.selectedId = item.id
                        onMediaSelected(canonicalId)
                    }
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
    session: SearchSession,
    restore: String?,
    selection: SelectionState,
    focus: SearchFocus,
    onQueryChange: (String) -> Unit,
    onItemSelected: (MediaItem) -> Unit,
    rail: @Composable BoxScope.() -> Unit,
) {
    val query = session.results.query
    val field = remember { FocusRequester() }
    var pending by remember(query) { mutableStateOf(false) }
    FocusPendingSearch(session, focus, pending) { pending = false }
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
                modifier = Modifier.focusRequester(field).onFocusChanged { if (!it.isFocused) pending = false },
                onQueryChange = onQueryChange,
                onSearchAction = {
                    keyboard?.hide()
                    pending = true
                },
            )
            if (selection == SelectionState.Failed) {
                Spacer(Modifier.height(ERROR_SPACING))
                SelectionError()
            }
            Spacer(Modifier.height(FIELD_SPACING))
            SearchResultsColumn(
                session = session,
                restore = restore,
                onRetry = {
                    field.requestFocus()
                    onQueryChange(query)
                },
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

@Composable
private fun FocusPendingSearch(
    session: SearchSession,
    focus: SearchFocus,
    pending: Boolean,
    onFocused: () -> Unit,
) {
    val results = session.results.results
    val row =
        when {
            results.movies.isNotEmpty() -> session.movies
            results.series.isNotEmpty() -> session.series
            session.results.status == SearchStatus.Idle && session.popular.isNotEmpty() -> session.movies
            else -> null
        }
    LaunchedEffect(pending, row) {
        if (pending && row != null) {
            row.scrollToItem(0)
            snapshotFlow {
                row.layoutInfo.visibleItemsInfo
                    .firstOrNull()
                    ?.index
            }.first { it == 0 }
            focus.firstCard.requestFocus()
            onFocused()
        }
    }
}

private val CONTENT_START_PADDING = 100.dp
private val CONTENT_END_PADDING = 48.dp
private val CONTENT_TOP_PADDING = 32.dp
private val HEADER_SPACING = 12.dp
private val ERROR_SPACING = 10.dp
private val FIELD_SPACING = 20.dp
