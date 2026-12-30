package app.homeflix.tv.feature.library

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import app.homeflix.tv.core.catalog.LibrarySummary
import app.homeflix.tv.core.catalog.MediaItem
import app.homeflix.tv.core.catalog.MediaPage
import app.homeflix.tv.core.designsystem.HomeflixTheme
import app.homeflix.tv.core.designsystem.TvNavProfile
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LibraryScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun shouldRenderGridItems() {
        composeRule.setContent {
            HomeflixTheme {
                libraryScreen(FakeLibraryGateway())
            }
        }

        composeRule.onNodeWithText("Movies").assertExists()
        composeRule.onNodeWithText("2").assertExists()
        composeRule.onNodeWithContentDescription("One card").assertExists()
        composeRule.onNodeWithContentDescription("Two card").assertExists()
    }

    @Test
    fun shouldReloadOnFilterChange() {
        val gateway = FakeLibraryGateway()
        val visible = mutableStateOf(true)
        val session = LibrarySession()
        composeRule.setContent {
            HomeflixTheme {
                if (visible.value) libraryScreen(gateway, session) { visible.value = false }
            }
        }

        composeRule.onNodeWithContentDescription("Genre filter").performClick()
        composeRule.onNodeWithContentDescription("Drama option").performClick()

        composeRule.runOnIdle {
            assertEquals(
                "Drama",
                gateway.pageRequests
                    .last()
                    .selection.genre,
            )
            assertEquals(0, gateway.pageRequests.last().startIndex)
        }
        val requests = gateway.pageRequests.size
        composeRule.onNodeWithContentDescription("Two card").requestFocus().performClick()
        composeRule.onNodeWithContentDescription("Two card").assertDoesNotExist()
        composeRule.runOnIdle { visible.value = true }

        composeRule.onNodeWithContentDescription("Two card").assertIsFocused()
        composeRule.onNodeWithText("Drama").assertExists()
        composeRule.runOnIdle { assertEquals(requests + 1, gateway.pageRequests.size) }
        composeRule.onNodeWithContentDescription("Two card").performClick()
        gateway.items = listOf(mediaItem("item-one", "One"), mediaItem("item-three", "Three"))
        composeRule.runOnIdle { visible.value = true }

        composeRule.onNodeWithContentDescription("Three card").assertExists()
        composeRule.onNodeWithContentDescription("Two card").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Clear filter").assertIsFocused()
    }

    @Test
    fun shouldShowSkeletonWhileLoading() {
        composeRule.setContent {
            HomeflixTheme {
                libraryScreen(FakeLibraryGateway(pagePending = true))
            }
        }

        composeRule.onNodeWithContentDescription("Loading Movies").assertExists()
    }

    @Test
    fun shouldShowRetryOnFailure() {
        composeRule.setContent {
            HomeflixTheme {
                libraryScreen(FakeLibraryGateway(pageFailure = true))
            }
        }

        composeRule.onNodeWithText("Can’t load this library.").assertExists()
        composeRule.onNodeWithContentDescription("Retry").assertExists()
    }
}

@androidx.compose.runtime.Composable
private fun libraryScreen(
    gateway: FakeLibraryGateway,
    session: LibrarySession = androidx.compose.runtime.remember { LibrarySession() },
    onSelected: (String) -> Unit = {},
) {
    LibraryScreen(
        gateway = gateway,
        userId = "user-one",
        library = moviesLibrary(),
        libraries = listOf(moviesLibrary()),
        profile = TvNavProfile(name = "Darrow", avatarUrl = null),
        onHomeSelected = {},
        onLibrarySelected = {},
        session = session,
        onMediaSelected = onSelected,
        onProfileSelected = {},
    )
}

private fun moviesLibrary(): LibrarySummary =
    LibrarySummary(
        id = "movies-view",
        name = "Movies",
        collectionType = "movies",
    )

private class FakeLibraryGateway(
    private val pageFailure: Boolean = false,
    private val pagePending: Boolean = false,
) : LibraryGateway {
    val pageRequests = mutableListOf<LibraryPageRequest>()
    var items = listOf(mediaItem("item-one", "One"), mediaItem("item-two", "Two"))

    override suspend fun fetchLibraries(userId: String): List<LibrarySummary> = listOf(moviesLibrary())

    override suspend fun fetchPage(
        userId: String,
        request: LibraryPageRequest,
    ): MediaPage {
        pageRequests += request
        if (pagePending) {
            awaitCancellation()
        }
        check(!pageFailure) { "library unavailable" }
        return MediaPage(
            items = items,
            totalRecordCount = items.size,
        )
    }

    override suspend fun fetchFilterOptions(
        userId: String,
        libraryId: String,
    ): LibraryFilterOptions =
        LibraryFilterOptions(
            genres = listOf("Drama"),
            decades = LibraryFilters.decadesFromYears(listOf(1994)),
        )
}

private fun mediaItem(
    id: String,
    name: String,
): MediaItem =
    MediaItem(
        id = id,
        name = name,
        type = "Movie",
        seriesId = null,
        year = 2026,
        overview = null,
        genres = emptyList(),
        primaryImageUrl = null,
        backdropImageUrl = null,
        playedPercentage = null,
    )
