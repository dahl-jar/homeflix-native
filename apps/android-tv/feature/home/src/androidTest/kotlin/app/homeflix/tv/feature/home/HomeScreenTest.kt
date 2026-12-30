package app.homeflix.tv.feature.home

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import app.homeflix.tv.core.catalog.LibrarySummary
import app.homeflix.tv.core.designsystem.HomeflixTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun shouldScrollLongRailWithoutMovingProfile() {
        val libraries = List(30) { LibrarySummary("id-$it", "Library $it", "movies") }
        composeRule.setContent {
            HomeflixTheme { HomeCatalog(homeContent(), viewer(), {}, {}, libraries = libraries) }
        }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        repeat(libraries.size) {
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        }

        composeRule.onNodeWithContentDescription("Library 29").assertIsFocused().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Switch profile").assertIsDisplayed()
    }

    @Test
    fun shouldFocusFirstContinueCard() {
        setHomeCatalog()

        composeRule.onNodeWithContentDescription("Episode One card").assertIsFocused()
        composeRule.onNodeWithContentDescription("Hero Episode One").assertExists()
        composeRule.onNodeWithContentDescription("Hero metadata").assertExists()
        composeRule.onNodeWithText("SERIES").assertExists()
        composeRule.onNodeWithContentDescription("45% watched").assertExists()
    }

    @Test
    fun shouldRestoreRowAndCardUntilRemoved() {
        val session = HomeFocus()
        val content = mutableStateOf<HomeContent?>(homeContent())
        composeRule.setContent {
            HomeflixTheme {
                content.value?.let { HomeCatalog(it, viewer(), {}, {}, focus = session) }
            }
        }
        composeRule.onNodeWithContentDescription("Episode One card").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithContentDescription("Featured One card").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.runOnIdle { content.value = null }
        composeRule.waitForIdle()
        composeRule.runOnIdle { content.value = homeContent() }
        composeRule.onNodeWithContentDescription("Featured Two card").assertIsFocused()

        composeRule.runOnIdle { content.value = homeContent().copy(featured = homeContent().featured.reversed()) }
        composeRule.onNodeWithContentDescription("Featured Two card").assertIsFocused()
        composeRule.runOnIdle { content.value = homeContent().copy(featured = emptyList()) }
        composeRule.onNodeWithContentDescription("Episode One card").assertIsFocused()
    }

    @Test
    fun shouldLeaveFocusOnNavigationDuringRefresh() {
        val content = mutableStateOf(homeContent())
        composeRule.setContent {
            HomeflixTheme { HomeCatalog(content.value, viewer(), {}, {}) }
        }
        composeRule.onNodeWithContentDescription("Episode One card").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithContentDescription("Featured One card").performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithContentDescription("Featured Two card").performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithContentDescription("Episode One card").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithContentDescription("Featured One card").performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.onNodeWithContentDescription("Home selected").assertIsFocused()

        val fresh = homeContent()
        composeRule.runOnIdle { content.value = fresh.copy(featured = fresh.featured + fresh.rails.last().items) }

        composeRule.onNodeWithContentDescription("Home selected").assertIsFocused()
        composeRule.onNodeWithContentDescription("Hero Featured One").assertExists()
    }

    @Test
    fun shouldPositionFirstRailBelowHero() {
        setHomeCatalog()

        val viewportHeight =
            composeRule
                .onRoot()
                .fetchSemanticsNode()
                .boundsInRoot.height
        val firstRailTop =
            composeRule
                .onNodeWithContentDescription("Episode One card")
                .fetchSemanticsNode()
                .boundsInRoot.top

        assertTrue(
            "First rail is above hero boundary",
            firstRailTop >= viewportHeight * MIN_FIRST_RAIL_TOP_FRACTION,
        )
    }

    @Test
    fun shouldFillHeroWithArtwork() {
        setHomeCatalog()

        val viewportWidth =
            composeRule
                .onRoot()
                .fetchSemanticsNode()
                .boundsInRoot.width
        val artworkBounds =
            composeRule
                .onNodeWithContentDescription("Hero artwork")
                .fetchSemanticsNode()
                .boundsInRoot

        assertTrue("Hero artwork is not full-bleed", artworkBounds.width >= viewportWidth * MIN_ARTWORK_WIDTH_FRACTION)
        assertEquals("Hero artwork does not start at the top", 0f, artworkBounds.top, TOP_EDGE_TOLERANCE)
    }

    @Test
    fun shouldShowLeftNavigationRailAndProfileHeader() {
        setHomeCatalog()

        val viewport =
            composeRule
                .onRoot()
                .fetchSemanticsNode()
                .boundsInRoot
        val homeRight =
            composeRule
                .onNodeWithContentDescription("Home selected")
                .fetchSemanticsNode()
                .boundsInRoot.right
        val cardLeft =
            composeRule
                .onNodeWithContentDescription("Episode One card")
                .fetchSemanticsNode()
                .boundsInRoot.left
        val profile =
            composeRule
                .onNodeWithContentDescription("Switch profile")
                .fetchSemanticsNode()
                .boundsInRoot

        assertTrue("Home entry is outside left navigation", homeRight < cardLeft)
        assertTrue(
            "Profile is not at the top right",
            profile.left > viewport.width / 2 && profile.top < viewport.height / 4,
        )
    }

    @Test
    fun shouldMoveFocusUpToProfile() {
        setHomeCatalog()

        composeRule.onNodeWithContentDescription("Episode One card").performKeyInput {
            pressKey(Key.DirectionUp)
        }

        composeRule.onNodeWithContentDescription("Switch profile").assertIsFocused()
        composeRule.onNodeWithContentDescription("Switch profile").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeRule.onNodeWithContentDescription("Episode One card").assertIsFocused()
    }

    @Test
    fun shouldNotMoveRightIntoProfile() {
        setHomeCatalog()

        composeRule.onNodeWithContentDescription("Episode One card").performKeyInput {
            repeat(LAST_CONTINUE_CARD_INDEX) { pressKey(Key.DirectionRight) }
        }
        composeRule.onNodeWithContentDescription("Episode Eight card").assertIsFocused()
        composeRule.onNodeWithContentDescription("Episode Eight card").performKeyInput {
            pressKey(Key.DirectionRight)
        }

        composeRule.onNodeWithContentDescription("Episode Eight card").assertIsFocused()
    }

    @Test
    fun shouldStayInRowWhenMovingLeftFromSecondCard() {
        setHomeCatalog()

        composeRule.onNodeWithContentDescription("Episode One card").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.onNodeWithContentDescription("Episode Two card").performKeyInput {
            pressKey(Key.DirectionLeft)
        }

        composeRule.onNodeWithContentDescription("Episode One card").assertIsFocused()
    }

    @Test
    fun shouldReturnToFirstRowAfterScrollingDownAndUp() {
        setHomeCatalog()

        composeRule.onNodeWithContentDescription("Episode One card").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeRule.onNodeWithContentDescription("Featured One card").assertIsFocused().performKeyInput {
            pressKey(Key.DirectionUp)
        }

        composeRule.onNodeWithContentDescription("Episode One card").assertIsFocused()
    }

    @Test
    fun shouldReturnFocusFromRailToCards() {
        setHomeCatalog()

        composeRule.onNodeWithContentDescription("Episode One card").performKeyInput {
            pressKey(Key.DirectionLeft)
        }
        composeRule.onNodeWithContentDescription("Home selected").assertIsFocused()
        composeRule.onNodeWithContentDescription("Home selected").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.onNodeWithContentDescription("Episode One card").assertIsFocused()
    }

    @Test
    fun shouldUpdateHeroAndSelectionOnFocus() {
        var selectedId: String? = null
        setHomeCatalog(onMediaSelected = { selectedId = it })

        composeRule.onNodeWithContentDescription("Episode One card").performKeyInput {
            pressKey(Key.DirectionDown)
        }
        composeRule.onNodeWithContentDescription("Featured One card").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.onNodeWithContentDescription("Featured Two card").assertIsFocused()
        composeRule.onNodeWithContentDescription("Hero Featured Two").assertExists()
        composeRule.onNodeWithContentDescription("Featured Two card").performKeyInput {
            pressKey(Key.Enter)
        }

        composeRule.runOnIdle {
            assertEquals("featured-two", selectedId)
        }
    }

    @Test
    fun shouldPinFocusedCardAtRailStart() {
        setHomeCatalog()

        composeRule.onNodeWithContentDescription("Episode One card").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.onNodeWithContentDescription("Episode Two card").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        composeRule.onNodeWithContentDescription("Episode Three card").assertIsFocused()

        val viewportWidth =
            composeRule
                .onRoot()
                .fetchSemanticsNode()
                .boundsInRoot.width
        val focusedLeft =
            composeRule
                .onNodeWithContentDescription("Episode Three card")
                .fetchSemanticsNode()
                .boundsInRoot.left

        assertTrue(
            "Focused card is not pinned near the rail start",
            focusedLeft <= viewportWidth * MAX_PINNED_CARD_LEFT_FRACTION,
        )
    }

    @Test
    fun shouldShowSkeletonWhileLoading() {
        composeRule.setContent {
            HomeflixTheme {
                HomeScreen(
                    gateway = PendingHomeGateway(),
                    viewer = viewer(),
                    onMediaSelected = {},
                    onProfileSelected = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Loading Homeflix").assertExists()
    }

    @Test
    fun shouldShowCachedContentWhileRefreshing() {
        composeRule.setContent {
            HomeflixTheme {
                HomeScreen(
                    gateway = PendingHomeGateway(),
                    viewer = viewer(),
                    onMediaSelected = {},
                    onProfileSelected = {},
                    cachedContent = homeContent(),
                )
            }
        }

        composeRule.onNodeWithContentDescription("Episode One card").assertExists()
    }

    @Test
    fun shouldKeepCachedTitlesOnFailure() {
        val gateway = FakeHomeGateway(failure = IllegalStateException("offline"))
        composeRule.setContent {
            HomeflixTheme {
                HomeScreen(gateway, viewer(), {}, {}, cachedContent = homeContent())
            }
        }
        composeRule.onNodeWithContentDescription("Episode One card").assertIsFocused()
    }

    @Test
    fun shouldSaveRefreshedTitles() {
        val fresh = homeContent().copy(rails = emptyList())
        val gateway = FakeHomeGateway(fresh)
        var saved: HomeContent? = null
        composeRule.setContent {
            HomeflixTheme {
                HomeScreen(gateway, viewer(), {}, {}, cachedContent = homeContent(), onContentLoaded = { saved = it })
            }
        }
        composeRule.onNodeWithContentDescription("Featured One card").assertIsFocused()
        composeRule.runOnIdle { assertEquals(fresh, saved) }
    }

    @Test
    fun shouldShowEmptyLibrary() {
        composeRule.setContent {
            HomeflixTheme {
                HomeScreen(
                    gateway = FakeHomeGateway(HomeContent(emptyList(), emptyList())),
                    cachedContent = homeContent(),
                    viewer = viewer(),
                    onMediaSelected = {},
                    onProfileSelected = {},
                )
            }
        }

        composeRule.onNodeWithText("Your library is ready.").assertExists()
    }

    @Test
    fun shouldShowLoadError() {
        composeRule.setContent {
            HomeflixTheme {
                HomeScreen(
                    gateway = FakeHomeGateway(failure = IllegalStateException("offline")),
                    viewer = viewer(),
                    onMediaSelected = {},
                    onProfileSelected = {},
                )
            }
        }

        composeRule.onNodeWithText("Can’t load Homeflix.").assertExists()
    }

    private fun setHomeCatalog(onMediaSelected: (String) -> Unit = {}) {
        composeRule.setContent {
            HomeflixTheme {
                HomeCatalog(
                    content = homeContent(),
                    viewer = viewer(),
                    onMediaSelected = onMediaSelected,
                    onProfileSelected = {},
                )
            }
        }
    }
}

private const val LAST_CONTINUE_CARD_INDEX = 7
private const val MIN_FIRST_RAIL_TOP_FRACTION = 0.5f
private const val MAX_PINNED_CARD_LEFT_FRACTION = 0.25f
private const val MIN_ARTWORK_WIDTH_FRACTION = 0.98f
private const val TOP_EDGE_TOLERANCE = 0.5f
