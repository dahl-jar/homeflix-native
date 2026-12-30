package app.homeflix.tv.feature.search

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.designsystem.HomeflixTheme
import app.homeflix.tv.core.designsystem.TvNavProfile
import app.homeflix.tv.feature.search.requests.SearchGateway
import app.homeflix.tv.feature.search.requests.SearchRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SearchScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun shouldShowPopularWhenBlank() {
        var opened: String? = null
        setSearchScreen(FakeSearchGateway()) { opened = it }

        composeRule.onNodeWithText("Popular on Homeflix").assertExists()
        composeRule.onNodeWithContentDescription("Hunter card").performClick()
        composeRule.runOnIdle { assertEquals("hunter", opened) }
    }

    @Test
    fun shouldShowMovieAndSeriesRails() {
        setSearchScreen(FakeSearchGateway())

        composeRule.onNodeWithContentDescription("Search query").performTextInput("du")

        composeRule.waitUntilExists("Dune Prophecy card")
        composeRule.onNodeWithText("Movies").assertExists()
        composeRule.onNodeWithContentDescription("Dune card").assertExists()
        composeRule.onNodeWithText("Series").assertExists()
    }

    @Test
    fun shouldOpenCanonicalItem() {
        val gateway = FakeSearchGateway()
        var selectedId: String? = null
        setSearchScreen(gateway, onMediaSelected = { selectedId = it })
        composeRule.onNodeWithContentDescription("Search query").performTextInput("du")
        composeRule.waitUntilExists("Dune Prophecy card")

        composeRule.onNodeWithContentDescription("Dune Prophecy card").performClick()

        composeRule.runOnIdle {
            assertEquals("canonical-1", selectedId)
            assertEquals(listOf("ext-1"), gateway.resolvedIds)
        }
    }

    @Test
    fun shouldOpenLibraryItemDirectly() {
        val gateway = FakeSearchGateway()
        var selectedId: String? = null
        setSearchScreen(gateway, onMediaSelected = { selectedId = it })
        composeRule.onNodeWithContentDescription("Search query").performTextInput("du")
        composeRule.waitUntilExists("Dune card")

        composeRule.onNodeWithContentDescription("Dune card").performClick()

        composeRule.runOnIdle {
            assertEquals("dune-1", selectedId)
            assertEquals(emptyList<String>(), gateway.resolvedIds)
        }
    }

    @Test
    fun shouldShowSelectionError() {
        setSearchScreen(FakeSearchGateway(resolveFailure = true))
        composeRule.onNodeWithContentDescription("Search query").performTextInput("du")
        composeRule.waitUntilExists("Dune Prophecy card")

        composeRule.onNodeWithContentDescription("Dune Prophecy card").performClick()

        composeRule.waitUntil(WAIT_MILLIS) {
            composeRule.onAllNodesWithText("Could not add this title. Try again.").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun shouldShowSkeletonWhileSearching() {
        setSearchScreen(FakeSearchGateway(searchPending = true))

        composeRule.onNodeWithContentDescription("Search query").performTextInput("du")

        composeRule.onNodeWithContentDescription("Searching movies").assertExists()
    }

    @Test
    fun shouldExplainEmptySearch() {
        setSearchScreen(FakeSearchGateway(emptySearch = true))

        composeRule.onNodeWithContentDescription("Search query").performTextInput("missing")

        composeRule.waitUntil(WAIT_MILLIS) {
            composeRule
                .onAllNodesWithText(
                    "No films or series found. Try another search.",
                ).fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun shouldRetryFailedSearch() {
        val gateway = FakeSearchGateway(failSearch = true)
        setSearchScreen(gateway)
        composeRule.onNodeWithContentDescription("Search query").performTextInput("du")
        composeRule.waitUntilExists("Retry search")
        composeRule.onNodeWithText("Search is unavailable. Try again.").assertExists()

        gateway.failSearch = false
        composeRule.onNodeWithContentDescription("Retry search").requestFocus().performClick()
        composeRule.onNodeWithContentDescription("Search query").assertIsFocused()

        composeRule.waitUntilExists("Dune Prophecy card")
        composeRule.onNodeWithText("Search is unavailable. Try again.").assertDoesNotExist()
    }

    @Test
    fun shouldFocusDelayedResult() {
        val ready = CompletableDeferred<Unit>()
        setSearchScreen(FakeSearchGateway(ready = ready))
        composeRule.onNodeWithContentDescription("Search query").performTextInput("du")
        composeRule.onNodeWithContentDescription("Search query").performImeAction()

        ready.complete(Unit)

        composeRule.waitUntilExists("Dune card")
        composeRule.onNodeWithContentDescription("Dune card").assertIsFocused()
    }

    @Test
    fun shouldCancelFocusRequestWhenQueryChanges() {
        val ready = CompletableDeferred<Unit>()
        setSearchScreen(FakeSearchGateway(ready = ready))
        val field = composeRule.onNodeWithContentDescription("Search query")
        field.performTextInput("du")
        field.performImeAction()
        field.performTextInput("ne")
        ready.complete(Unit)

        composeRule.waitUntilExists("Dune card")
        field.assertIsFocused()
    }

    @Test
    fun shouldKeepNavigationFocusWhenResultsArrive() {
        val ready = CompletableDeferred<Unit>()
        setSearchScreen(FakeSearchGateway(ready = ready))
        val field = composeRule.onNodeWithContentDescription("Search query")
        field.performTextInput("du")
        field.performImeAction()
        composeRule.onNodeWithContentDescription("Home").requestFocus()
        ready.complete(Unit)

        composeRule.waitUntilExists("Dune card")
        composeRule.onNodeWithContentDescription("Home").assertIsFocused()
    }

    @Test
    fun shouldIgnoreSecondSelectionWhileResolving() {
        val resolution = CompletableDeferred<Unit>()
        val opened = mutableListOf<String>()
        setSearchScreen(FakeSearchGateway(resolution = resolution)) { opened.add(it) }
        composeRule.onNodeWithContentDescription("Search query").performTextInput("du")
        composeRule.waitUntilExists("Dune Prophecy card")
        composeRule.onNodeWithContentDescription("Dune Prophecy card").performClick()
        composeRule.onNodeWithContentDescription("Dune card").performClick()
        resolution.complete(Unit)

        composeRule.runOnIdle { assertEquals(listOf("canonical-1"), opened) }
    }

    @Test
    fun shouldFocusFieldFirst() {
        setSearchScreen(FakeSearchGateway())

        composeRule.onNodeWithContentDescription("Search query").assertIsFocused()
    }

    @Test
    fun shouldFocusFirstResultOnSearch() {
        val fullSearch = CompletableDeferred<Unit>()
        setSearchScreen(FakeSearchGateway(earlierMatches = 9, fullSearch = fullSearch))
        composeRule.onNodeWithContentDescription("Search query").performTextInput("du")
        composeRule.waitUntilExists("Dune card")
        fullSearch.complete(Unit)
        composeRule.waitUntilExists("Dune Prophecy card")

        composeRule.onNodeWithContentDescription("Search query").performImeAction()

        composeRule.onNodeWithContentDescription("Match 1 card").assertIsFocused()
    }

    @Test
    fun shouldRestoreSelectedResult() {
        val visible = mutableStateOf(true)
        val session = SearchSession()
        val gateway = FakeSearchGateway(earlierMatches = 9)
        setSearchScreen(gateway, visible = { visible.value }, session = session) { visible.value = false }
        composeRule.onNodeWithContentDescription("Search query").performTextInput("du")
        composeRule.waitUntilExists("Dune Prophecy card")
        composeRule.onNodeWithContentDescription("Dune Prophecy card").requestFocus().performClick()
        composeRule.onNodeWithContentDescription("Search query").assertDoesNotExist()

        composeRule.runOnIdle { visible.value = true }

        composeRule.onNodeWithText("du").assertExists()
        composeRule.onNodeWithContentDescription("Dune Prophecy card").assertIsFocused()
    }

    private fun setSearchScreen(
        gateway: SearchGateway,
        visible: () -> Boolean = { true },
        session: SearchSession = SearchSession(),
        onMediaSelected: (String) -> Unit = {},
    ) {
        composeRule.setContent {
            HomeflixTheme {
                if (!visible()) return@HomeflixTheme
                SearchScreen(
                    session = session,
                    gateway = gateway,
                    userId = "user-one",
                    profile = TvNavProfile(name = "Darrow", avatarUrl = null),
                    libraries = emptyList(),
                    onHomeSelected = {},
                    onLibrarySelected = {},
                    onProfileSelected = {},
                    onMediaSelected = onMediaSelected,
                    debounceMillis = 0,
                )
            }
        }
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.waitUntilExists(contentDescription: String) {
        waitUntil(WAIT_MILLIS) {
            onAllNodesWithContentDescription(contentDescription).fetchSemanticsNodes().isNotEmpty()
        }
    }
}

private class FakeSearchGateway(
    private val ready: CompletableDeferred<Unit> = CompletableDeferred(Unit),
    private val resolution: CompletableDeferred<Unit> = CompletableDeferred(Unit),
    private val searchPending: Boolean = false,
    private val emptySearch: Boolean = false,
    var failSearch: Boolean = false,
    private val resolveFailure: Boolean = false,
    private val earlierMatches: Int = 0,
    private val fullSearch: CompletableDeferred<Unit> = CompletableDeferred(Unit),
) : SearchGateway {
    val resolvedIds = mutableListOf<String>()

    override suspend fun search(
        userId: String,
        request: SearchRequest,
    ): List<MediaItem> {
        ready.await()
        if (searchPending) awaitCancellation()
        check(!failSearch) { "search unavailable" }
        if (emptySearch) return emptyList()
        val dune = mediaItem("dune-1", "Dune")
        return if (request.localOnly) {
            listOf(dune)
        } else {
            fullSearch.await()
            val earlier = List(earlierMatches) { index -> mediaItem("match-$index", "Match ${index + 1}") }
            earlier + dune + mediaItem("ext-1", "Dune Prophecy", type = "Series")
        }
    }

    override suspend fun fetchPopular(userId: String): List<MediaItem> = listOf(mediaItem("hunter", "Hunter"))

    override suspend fun resolveItemId(
        userId: String,
        itemId: String,
    ): String {
        resolution.await()
        resolvedIds += itemId
        check(!resolveFailure) { "materialization failed" }
        return "canonical-1"
    }
}

private fun mediaItem(
    id: String,
    name: String,
    type: String = "Movie",
): MediaItem =
    MediaItem(
        id = id,
        name = name,
        type = type,
        seriesId = null,
        year = null,
        overview = null,
        genres = emptyList(),
        primaryImageUrl = null,
        backdropImageUrl = null,
        playedPercentage = null,
    )

private const val WAIT_MILLIS = 5_000L
