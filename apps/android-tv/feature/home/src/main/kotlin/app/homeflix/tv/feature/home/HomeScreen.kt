package app.homeflix.tv.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.homeflix.tv.core.catalog.LibrarySummary
import app.homeflix.tv.core.designsystem.HomeflixStatusScreen
import kotlinx.coroutines.CancellationException

@Composable
fun HomeScreen(
    gateway: HomeGateway,
    viewer: HomeViewer,
    onMediaSelected: (String) -> Unit,
    onProfileSelected: () -> Unit,
    libraries: List<LibrarySummary> = emptyList(),
    onLibrarySelected: (LibrarySummary) -> Unit = {},
    onSearchSelected: () -> Unit = {},
    cachedContent: HomeContent? = null,
    onContentLoaded: (HomeContent?) -> Unit = {},
    focus: HomeFocus = remember(viewer.id) { HomeFocus() },
) {
    var state by remember(gateway, viewer.id) {
        mutableStateOf<HomeUiState>(
            if (cachedContent != null) HomeUiState.Content(cachedContent) else HomeUiState.Loading,
        )
    }

    LaunchedEffect(gateway, viewer.id) {
        val loaded = loadHome(gateway, viewer.id, previous = (state as? HomeUiState.Content)?.value)
        if (loaded is HomeUiState.Content) {
            onContentLoaded(loaded.value)
            state = loaded
        } else if (loaded == HomeUiState.Empty) {
            onContentLoaded(null)
            state = loaded
        } else if (state !is HomeUiState.Content) {
            state = loaded
        }
    }

    when (val current = state) {
        HomeUiState.Loading -> HomeSkeleton()
        HomeUiState.Empty ->
            HomeflixStatusScreen("Your library is ready.", "Add media to start watching")
        HomeUiState.Error ->
            HomeflixStatusScreen("Can’t load Homeflix.", "Check the server connection")
        is HomeUiState.Content ->
            HomeCatalog(
                content = current.value,
                focus = focus,
                viewer = viewer,
                onMediaSelected = onMediaSelected,
                onProfileSelected = onProfileSelected,
                libraries = libraries,
                onLibrarySelected = onLibrarySelected,
                onSearchSelected = onSearchSelected,
            )
    }
}

private suspend fun loadHome(
    gateway: HomeGateway,
    userId: String,
    previous: HomeContent?,
): HomeUiState =
    try {
        val content = HomePolicy.keepMissing(gateway.fetchHome(userId), previous)
        if (content.featured.isEmpty() && content.rails.isEmpty()) {
            HomeUiState.Empty
        } else {
            HomeUiState.Content(content)
        }
    } catch (failure: CancellationException) {
        throw failure
    } catch (_: Exception) {
        HomeUiState.Error
    }
