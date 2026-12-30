package app.homeflix.tv.feature.search

import app.homeflix.tv.core.catalog.MediaItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchControllerTest {
    private val gateway = FakeSearchGateway()
    private val states = mutableListOf<SearchUiState>()

    @Test
    fun `should debounce query`() =
        runTest {
            val controller = controller()

            controller.onQuery("du")
            advanceTimeBy(DEBOUNCE_MILLIS - 1)
            runCurrent()
            assertTrue(gateway.requests.isEmpty())

            advanceTimeBy(1)
            runCurrent()

            assertEquals(
                listOf(SearchRequest("du", localOnly = true), SearchRequest("du", localOnly = false)),
                gateway.requests,
            )
            assertEquals(SearchStatus.Loading, states.last().status)
        }

    @Test
    fun `should publish library before merged`() =
        runTest {
            val controller = controller()
            controller.onQuery("du")
            advanceTimeBy(DEBOUNCE_MILLIS)
            runCurrent()

            gateway.complete("du", localOnly = true, listOf(mediaItem("dune")))
            runCurrent()
            assertEquals(SearchStatus.LibraryReady, states.last().status)
            assertEquals(listOf("dune"), resultIds())

            gateway.complete("du", localOnly = false, listOf(mediaItem("dune"), mediaItem("ext")))
            runCurrent()

            assertEquals(SearchStatus.Ready, states.last().status)
            assertEquals(listOf("dune", "ext"), resultIds())
            assertEquals(setOf("dune"), states.last().results.libraryIds)
        }

    @Test
    fun `should keep library results on merged failure`() =
        runTest {
            val controller = controller()
            controller.onQuery("du")
            advanceTimeBy(DEBOUNCE_MILLIS)
            runCurrent()
            gateway.complete("du", localOnly = true, listOf(mediaItem("dune")))
            runCurrent()

            gateway.fail("du", localOnly = false)
            runCurrent()

            assertEquals(SearchStatus.Error, states.last().status)
            assertEquals(listOf("dune"), resultIds())
        }

    @Test
    fun `should show merged results when library search fails`() =
        runTest {
            val controller = controller()
            controller.onQuery("du")
            advanceTimeBy(DEBOUNCE_MILLIS)
            runCurrent()

            gateway.fail("du", localOnly = true)
            runCurrent()
            gateway.complete("du", localOnly = false, listOf(mediaItem("external")))
            runCurrent()

            assertEquals(SearchStatus.Ready, states.last().status)
            assertEquals(listOf("external"), resultIds())
            assertTrue(
                states
                    .last()
                    .results.libraryIds
                    .isEmpty(),
            )
        }

    @Test
    fun `should show immediately available results`() =
        runTest {
            gateway.immediateResults = listOf(mediaItem("dune"))
            val controller = controller()

            controller.onQuery("du")
            advanceTimeBy(DEBOUNCE_MILLIS)
            runCurrent()

            assertEquals(SearchStatus.Ready, states.last().status)
            assertEquals(listOf("dune"), resultIds())
            assertEquals(setOf("dune"), states.last().results.libraryIds)
        }

    @Test
    fun `should wait for library after merged results arrive`() =
        runTest {
            val controller = controller()
            controller.onQuery("du")
            advanceTimeBy(DEBOUNCE_MILLIS)
            runCurrent()
            gateway.complete("du", localOnly = false, listOf(mediaItem("dune"), mediaItem("external")))
            runCurrent()
            assertEquals(SearchStatus.Loading, states.last().status)

            gateway.complete("du", localOnly = true, listOf(mediaItem("dune")))
            runCurrent()

            assertEquals(SearchStatus.Ready, states.last().status)
            assertEquals(listOf("dune", "external"), resultIds())
            assertEquals(setOf("dune"), states.last().results.libraryIds)
        }

    @Test
    fun `should resolve immediately available item`() =
        runTest {
            gateway.immediateItemId = "canonical"
            val controller = controller()
            val resolved = mutableListOf<String?>()

            controller.select("external", resolved::add)
            runCurrent()

            assertEquals(listOf("canonical"), resolved)
        }

    @Test
    fun `should ignore stale results`() =
        runTest {
            val controller = controller()
            controller.onQuery("du")
            advanceTimeBy(DEBOUNCE_MILLIS)
            runCurrent()

            controller.onQuery("dun")
            gateway.complete("du", localOnly = true, listOf(mediaItem("stale")))
            gateway.complete("du", localOnly = false, listOf(mediaItem("stale")))
            runCurrent()

            assertEquals(SearchStatus.Debouncing, states.last().status)
            assertTrue(resultIds().isEmpty())
        }

    @Test
    fun `should cancel debounce when query clears`() =
        runTest {
            val controller = controller()
            controller.onQuery("du")
            runCurrent()

            controller.onQuery("")
            advanceTimeBy(DEBOUNCE_MILLIS)
            runCurrent()

            assertEquals(SearchStatus.Idle, states.last().status)
            assertTrue(gateway.requests.isEmpty())
        }

    @Test
    fun `should cancel library wait when query changes`() =
        runTest {
            val controller = controller()
            controller.onQuery("du")
            advanceTimeBy(DEBOUNCE_MILLIS)
            runCurrent()
            gateway.complete("du", localOnly = false, listOf(mediaItem("stale")))
            runCurrent()

            controller.onQuery("new query")
            runCurrent()

            assertEquals(SearchStatus.Debouncing, states.last().status)
            assertTrue(resultIds().isEmpty())
        }

    @Test
    fun `should go idle on blank query`() =
        runTest {
            val controller = controller()

            controller.onQuery("  ")
            advanceTimeBy(DEBOUNCE_MILLIS)
            runCurrent()

            assertEquals(SearchStatus.Idle, states.last().status)
            assertTrue(gateway.requests.isEmpty())
        }

    @Test
    fun `should resolve selected item`() =
        runTest {
            val controller = controller()
            val resolved = mutableListOf<String?>()

            controller.select("external", resolved::add)
            runCurrent()
            gateway.resolution.complete("canonical")
            runCurrent()

            assertEquals(listOf("canonical"), resolved)
        }

    @Test
    fun `should cancel item resolution when query changes`() =
        runTest {
            val controller = controller()
            val resolved = mutableListOf<String?>()
            controller.select("external", resolved::add)
            runCurrent()

            controller.onQuery("new query")
            gateway.resolution.complete("stale")
            runCurrent()

            assertTrue(resolved.isEmpty())
        }

    @Test
    fun `should cancel item resolution on disposal`() =
        runTest {
            val controller = controller()
            val resolved = mutableListOf<String?>()
            controller.select("external", resolved::add)
            runCurrent()

            controller.dispose()
            gateway.resolution.complete("stale")
            runCurrent()

            assertTrue(resolved.isEmpty())
        }

    @Test
    fun `should cancel selection before it starts`() =
        runTest {
            gateway.immediateItemId = "canonical"
            val controller = controller()
            val resolved = mutableListOf<String?>()

            controller.select("external", resolved::add)
            controller.dispose()
            runCurrent()

            assertTrue(resolved.isEmpty())
        }

    @Test
    fun `should cancel requests when disposed during loading`() =
        runTest {
            gateway.immediateResults = listOf(mediaItem("dune"))
            lateinit var controller: SearchController
            controller =
                SearchController(
                    scope = backgroundScope,
                    gateway = gateway,
                    userId = "user-one",
                    onState = { state ->
                        states.add(state)
                        if (state.status == SearchStatus.Loading) controller.dispose()
                    },
                )

            controller.onQuery("du")
            advanceTimeBy(DEBOUNCE_MILLIS)
            runCurrent()

            assertTrue(gateway.requests.isEmpty())
            assertEquals(SearchStatus.Loading, states.last().status)
        }

    @Test
    fun `should replace pending selection`() =
        runTest {
            val controller = controller()
            val resolved = mutableListOf<String?>()
            controller.select("external", resolved::add)
            runCurrent()

            controller.select("replacement", resolved::add)
            runCurrent()
            gateway.resolution.complete("canonical")
            runCurrent()

            assertEquals(listOf("canonical"), resolved)
        }

    @Test
    fun `should report failed resolution`() =
        runTest {
            val controller = controller()
            val resolved = mutableListOf<String?>()
            controller.select("external", resolved::add)
            runCurrent()

            gateway.resolution.completeExceptionally(IllegalStateException("resolution failed"))
            runCurrent()

            assertEquals(listOf<String?>(null), resolved)
        }

    private fun resultIds(): List<String> =
        states
            .last()
            .results.items
            .map(MediaItem::id)

    private fun TestScope.controller(): SearchController =
        SearchController(
            scope = backgroundScope,
            gateway = gateway,
            userId = "user-one",
            onState = states::add,
        )
}

private class FakeSearchGateway : SearchGateway {
    var immediateResults: List<MediaItem>? = null
    var immediateItemId: String? = null
    val requests = mutableListOf<SearchRequest>()
    val resolution = CompletableDeferred<String>()
    private val pending = mutableMapOf<SearchRequest, CompletableDeferred<List<MediaItem>>>()

    override suspend fun search(
        userId: String,
        request: SearchRequest,
    ): List<MediaItem> {
        requests += request
        immediateResults?.let { return it }
        return pending.getOrPut(request) { CompletableDeferred() }.await()
    }

    override suspend fun fetchPopular(userId: String): List<MediaItem> = emptyList()

    override suspend fun resolveItemId(
        userId: String,
        itemId: String,
    ): String = immediateItemId ?: resolution.await()

    fun complete(
        term: String,
        localOnly: Boolean,
        items: List<MediaItem>,
    ) {
        pending.getOrPut(SearchRequest(term, localOnly)) { CompletableDeferred() }.complete(items)
    }

    fun fail(
        term: String,
        localOnly: Boolean,
    ) {
        pending
            .getOrPut(SearchRequest(term, localOnly)) { CompletableDeferred() }
            .completeExceptionally(IllegalStateException("search failed"))
    }
}
