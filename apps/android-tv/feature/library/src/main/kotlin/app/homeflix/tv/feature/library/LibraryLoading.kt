package app.homeflix.tv.feature.library

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.snapshotFlow
import app.homeflix.tv.core.catalog.MediaPage
import kotlinx.coroutines.CancellationException

internal suspend fun loadPage(
    gateway: LibraryGateway,
    userId: String,
    libraryId: String,
    session: LibrarySession,
    refresh: Boolean = false,
): LibraryUiState.Content? {
    val pager = session.pager
    val selection = session.selection
    return try {
        val fetch: suspend (Int) -> MediaPage = { offset ->
            gateway.fetchPage(
                userId = userId,
                request =
                    LibraryPageRequest(
                        libraryId = libraryId,
                        selection = selection,
                        startIndex = offset,
                        limit = pager.pageSize,
                    ),
            )
        }
        if (refresh) pager.refresh(fetch) else pager.loadNext(fetch)
        LibraryUiState.Content(items = pager.items, total = pager.total)
    } catch (failure: CancellationException) {
        throw failure
    } catch (_: Exception) {
        null
    }
}

internal suspend fun loadFilterOptions(
    gateway: LibraryGateway,
    userId: String,
    libraryId: String,
): LibraryFilterOptions =
    try {
        gateway.fetchFilterOptions(userId, libraryId)
    } catch (failure: CancellationException) {
        throw failure
    } catch (_: Exception) {
        LibraryFilterOptions(genres = emptyList(), decades = emptyList())
    }

internal suspend fun observeLoadMore(
    gridState: LazyGridState,
    pager: LibraryPager,
    append: suspend () -> Unit,
) {
    snapshotFlow {
        gridState.layoutInfo.visibleItemsInfo
            .lastOrNull()
            ?.index ?: 0
    }.collect { lastVisibleIndex ->
        if (pager.shouldLoadMore(lastVisibleIndex)) {
            append()
        }
    }
}
