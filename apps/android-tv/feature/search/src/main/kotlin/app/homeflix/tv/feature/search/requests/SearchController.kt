package app.homeflix.tv.feature.search.requests

import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.feature.search.SearchStatus
import app.homeflix.tv.feature.search.SearchUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val DEBOUNCE_MILLIS = 350L

class SearchController(
    private val scope: CoroutineScope,
    private val gateway: SearchGateway,
    private val userId: String,
    private val onState: (SearchUiState) -> Unit,
    private val delayMillis: Long = DEBOUNCE_MILLIS,
) {
    private var active: Job? = null
    private var selection: Job? = null

    fun onQuery(raw: String) {
        dispose()
        val term = raw.trim()
        if (term.isEmpty()) {
            onState(SearchUiState(query = raw))
            return
        }
        onState(SearchUiState(query = raw, status = SearchStatus.Debouncing))
        active =
            scope.launch {
                delay(delayMillis)
                runSearch(raw, term)
            }
    }

    fun resume(saved: SearchUiState) {
        if (saved.status == SearchStatus.Loading || saved.status == SearchStatus.Debouncing) onQuery(saved.query)
        if (saved.status != SearchStatus.LibraryReady) return
        dispose()
        active =
            scope.launch {
                val request = SearchRequest(saved.query.trim(), localOnly = false)
                publish(saved.query, saved.results.items, attempt { gateway.search(userId, request) })
            }
    }

    fun select(
        itemId: String,
        onResolved: (String?) -> Unit,
    ) {
        selection?.cancel()
        selection =
            scope.launch {
                onResolved(attempt { gateway.resolveItemId(userId, itemId) })
            }
    }

    fun dispose() {
        active?.cancel()
        active = null
        selection?.cancel()
        selection = null
    }

    private suspend fun runSearch(
        query: String,
        term: String,
    ) = coroutineScope {
        onState(SearchUiState(query, SearchStatus.Loading))
        val libraryTask = async { attempt { gateway.search(userId, SearchRequest(term, localOnly = true)) } }
        val mergedTask = async { attempt { gateway.search(userId, SearchRequest(term, localOnly = false)) } }
        launch {
            val library = libraryTask.await() ?: return@launch
            if (mergedTask.isActive) {
                onState(SearchUiState(query, SearchStatus.LibraryReady, SearchContract.merge(library, null)))
            }
        }
        val merged = mergedTask.await()
        publish(query, libraryTask.await().orEmpty(), merged)
    }

    private fun publish(
        query: String,
        library: List<MediaItem>,
        merged: List<MediaItem>?,
    ) {
        val status = if (merged == null) SearchStatus.Error else SearchStatus.Ready
        onState(SearchUiState(query, status, SearchContract.merge(library, merged)))
    }
}

internal suspend fun <T> attempt(block: suspend () -> T): T? =
    try {
        block()
    } catch (failure: CancellationException) {
        throw failure
    } catch (_: Exception) {
        null
    }
