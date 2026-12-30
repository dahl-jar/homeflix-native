package app.homeflix.tv.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import app.homeflix.tv.core.catalog.LibrarySummary
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.core.designsystem.TvNavProfile
import app.homeflix.tv.core.designsystem.TvNavigationRail
import app.homeflix.tv.core.designsystem.libraryNavEntries
import app.homeflix.tv.core.designsystem.libraryNavRouter

@Composable
fun LibraryScreen(
    gateway: LibraryGateway,
    userId: String,
    library: LibrarySummary,
    libraries: List<LibrarySummary>,
    profile: TvNavProfile,
    onHomeSelected: () -> Unit,
    onLibrarySelected: (LibrarySummary) -> Unit,
    onMediaSelected: (String) -> Unit,
    onProfileSelected: () -> Unit,
    onSearchSelected: () -> Unit = {},
    session: LibrarySession = remember(userId, library.id) { LibrarySession() },
) {
    val selection = session.selection
    var options by remember(library.id) { mutableStateOf(LibraryFilterOptions(emptyList(), emptyList())) }
    var activePicker by remember(library.id) { mutableStateOf<LibraryFilterKind?>(null) }
    var lastPickerKind by remember(library.id) { mutableStateOf<LibraryFilterKind?>(null) }
    val pillFocusRequesters = remember { LibraryFilterKind.entries.associateWith { FocusRequester() } }
    val pager = session.pager
    val gridState = session.grid
    val restore = remember(pager) { session.selectedId }
    val contentFocusRequester = remember { FocusRequester() }

    LaunchedEffect(library.id) {
        options = loadFilterOptions(gateway, userId, library.id)
    }

    LibraryLoadEffects(
        gateway = gateway,
        userId = userId,
        libraryId = library.id,
        selection = selection,
        pager = pager,
        gridState = gridState,
        onState = { loaded -> session.state = loaded },
    )

    LaunchedEffect(activePicker) {
        if (activePicker == null && (restore == null || lastPickerKind != null)) {
            val pillFocusRequester = lastPickerKind?.let(pillFocusRequesters::get)
            (pillFocusRequester ?: contentFocusRequester).requestFocus()
        }
    }

    LibraryScaffold(
        library = library,
        libraries = libraries,
        profile = profile,
        state = session.state,
        restore = restore,
        selection = selection,
        options = options,
        gridState = gridState,
        activePicker = activePicker,
        contentFocusRequester = contentFocusRequester,
        onSelectionChanged = { changed -> if (selection != changed) session.reload(changed) },
        onOpenPicker = { kind ->
            lastPickerKind = kind
            activePicker = kind
        },
        onDismissPicker = { activePicker = null },
        pillFocusRequesters = pillFocusRequesters,
        onRetry = { session.reload(selection) },
        onMediaSelected = { id ->
            session.selectedId = id
            onMediaSelected(id)
        },
        onHomeSelected = onHomeSelected,
        onLibrarySelected = onLibrarySelected,
        onProfileSelected = onProfileSelected,
        onSearchSelected = onSearchSelected,
    )
}

@Composable
private fun LibraryScaffold(
    library: LibrarySummary,
    libraries: List<LibrarySummary>,
    profile: TvNavProfile,
    state: LibraryUiState,
    restore: String?,
    selection: LibraryFilterSelection,
    options: LibraryFilterOptions,
    gridState: LazyGridState,
    activePicker: LibraryFilterKind?,
    contentFocusRequester: FocusRequester,
    onSelectionChanged: (LibraryFilterSelection) -> Unit,
    onOpenPicker: (LibraryFilterKind) -> Unit,
    onDismissPicker: () -> Unit,
    pillFocusRequesters: Map<LibraryFilterKind, FocusRequester>,
    onRetry: () -> Unit,
    onMediaSelected: (String) -> Unit,
    onHomeSelected: () -> Unit,
    onLibrarySelected: (LibrarySummary) -> Unit,
    onProfileSelected: () -> Unit,
    onSearchSelected: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(HomeflixColors.Background),
    ) {
        LibraryContent(
            library = library,
            state = state,
            restore = restore,
            selection = selection,
            options = options,
            gridState = gridState,
            contentFocusRequester = contentFocusRequester,
            onOpenPicker = onOpenPicker,
            pillFocusRequesters = pillFocusRequesters,
            onClearRefinements = {
                onSelectionChanged(selection.copy(genre = null, decade = null, rating = null, status = null))
            },
            onRetry = onRetry,
            onMediaSelected = onMediaSelected,
        )
        LibraryRail(
            profile = profile,
            libraries = libraries,
            selectedId = library.id,
            contentFocusRequester = contentFocusRequester,
            onHomeSelected = onHomeSelected,
            onLibrarySelected = onLibrarySelected,
            onProfileSelected = onProfileSelected,
            onSearchSelected = onSearchSelected,
            modifier = Modifier.align(Alignment.TopStart),
        )
        activePicker?.let { kind ->
            LibraryFilterPicker(
                title = pickerTitle(kind),
                rows = pickerRows(kind, selection, options),
                onSelect = { key ->
                    onSelectionChanged(applyPickerSelection(kind, key, selection, options))
                    onDismissPicker()
                },
                onDismiss = onDismissPicker,
            )
        }
    }
}

@Composable
private fun LibraryLoadEffects(
    gateway: LibraryGateway,
    userId: String,
    libraryId: String,
    selection: LibraryFilterSelection,
    pager: LibraryPager,
    gridState: LazyGridState,
    onState: (LibraryUiState) -> Unit,
) {
    LaunchedEffect(pager) {
        if (pager.nextStartIndex() != 0) return@LaunchedEffect
        val loaded = loadPage(gateway, userId, libraryId, selection, pager)
        onState(loaded ?: LibraryUiState.Error)
        if (loaded != null) {
            gridState.scrollToItem(0)
        }
    }

    LaunchedEffect(pager, gridState) {
        observeLoadMore(gridState, pager) {
            loadPage(gateway, userId, libraryId, selection, pager)?.let(onState)
        }
    }
}

@Composable
private fun LibraryRail(
    profile: TvNavProfile,
    libraries: List<LibrarySummary>,
    selectedId: String,
    contentFocusRequester: FocusRequester,
    onHomeSelected: () -> Unit,
    onLibrarySelected: (LibrarySummary) -> Unit,
    onProfileSelected: () -> Unit,
    onSearchSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvNavigationRail(
        profile = profile,
        entries = libraryNavEntries(libraries, selectedId),
        contentFocusRequester = contentFocusRequester,
        onEntrySelected =
            libraryNavRouter(
                libraries = libraries.filterNot { it.id == selectedId },
                onHomeSelected = onHomeSelected,
                onLibrarySelected = onLibrarySelected,
                onSearchSelected = onSearchSelected,
            ),
        onProfileSelected = onProfileSelected,
        modifier = modifier,
    )
}

@Composable
private fun LibraryContent(
    library: LibrarySummary,
    state: LibraryUiState,
    restore: String?,
    selection: LibraryFilterSelection,
    options: LibraryFilterOptions,
    gridState: LazyGridState,
    contentFocusRequester: FocusRequester,
    onOpenPicker: (LibraryFilterKind) -> Unit,
    pillFocusRequesters: Map<LibraryFilterKind, FocusRequester>,
    onClearRefinements: () -> Unit,
    onRetry: () -> Unit,
    onMediaSelected: (String) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(top = CONTENT_TOP_PADDING)
                .focusRequester(contentFocusRequester)
                .focusRestorer()
                .focusGroup(),
    ) {
        LibraryHeader(
            name = library.name,
            total = (state as? LibraryUiState.Content)?.total,
            modifier = Modifier.padding(start = CONTENT_START_PADDING, end = CONTENT_END_PADDING),
        )
        Spacer(Modifier.height(HEADER_SPACING))
        LibraryFilterBar(
            selection = selection,
            options = options,
            onOpenPicker = onOpenPicker,
            onClearRefinements = onClearRefinements,
            pillFocusRequesters = pillFocusRequesters,
            startPadding = CONTENT_START_PADDING,
            endPadding = CONTENT_END_PADDING,
        )
        when (state) {
            LibraryUiState.Loading ->
                LibrarySkeleton(
                    libraryName = library.name,
                    modifier =
                        Modifier.padding(
                            start = CONTENT_START_PADDING,
                            top = FILTER_SPACING,
                            end = CONTENT_END_PADDING,
                        ),
                )

            LibraryUiState.Error ->
                LibraryError(
                    onRetry = onRetry,
                    modifier = Modifier.padding(start = CONTENT_START_PADDING),
                )

            is LibraryUiState.Content ->
                LibraryGrid(
                    items = state.items,
                    restore = restore,
                    gridState = gridState,
                    contentPadding =
                        PaddingValues(
                            start = CONTENT_START_PADDING,
                            top = FILTER_SPACING,
                            end = CONTENT_END_PADDING,
                            bottom = GRID_BOTTOM_PADDING,
                        ),
                    onMediaSelected = onMediaSelected,
                    modifier = Modifier.fillMaxSize(),
                )
        }
    }
}

private val CONTENT_START_PADDING = 100.dp
private val CONTENT_END_PADDING = 48.dp
private val CONTENT_TOP_PADDING = 32.dp
private val HEADER_SPACING = 12.dp
private val FILTER_SPACING = 16.dp
private val GRID_BOTTOM_PADDING = 44.dp
