package app.homeflix.tv.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.homeflix.tv.core.catalog.LibrarySummary
import coil3.compose.SubcomposeAsyncImage

const val TV_NAV_HOME_ENTRY_ID = "home"
const val TV_NAV_SEARCH_ENTRY_ID = "search"
private const val ANIME_LIBRARY_KEYWORD = "anime"

data class TvNavProfile(
    val name: String,
    val avatarUrl: String?,
)

data class TvNavEntry(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val selected: Boolean,
)

object TvNavEntryPolicy {
    fun allowsEntry(direction: FocusDirection): Boolean =
        direction == FocusDirection.Left || direction == FocusDirection.Enter
}

object TvNavProfilePolicy {
    fun allowsEntry(direction: FocusDirection): Boolean =
        direction == FocusDirection.Up || direction == FocusDirection.Enter
}

@Composable
fun TvNavigationRail(
    profile: TvNavProfile,
    entries: List<TvNavEntry>,
    contentFocusRequester: FocusRequester,
    onEntrySelected: (String) -> Unit,
    onProfileSelected: () -> Unit,
    modifier: Modifier = Modifier,
    selectedFocusRequester: FocusRequester? = null,
    profileFocusRequester: FocusRequester? = null,
) {
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier =
                Modifier
                    .fillMaxHeight()
                    .width(RAIL_SCRIM_WIDTH)
                    .background(
                        Brush.horizontalGradient(
                            0f to HomeflixColors.Background.copy(alpha = RAIL_SCRIM_ALPHA),
                            1f to Color.Transparent,
                        ),
                    ),
        ) {
            RailTiles(
                entries = entries,
                contentFocusRequester = contentFocusRequester,
                onEntrySelected = onEntrySelected,
                selectedFocusRequester = selectedFocusRequester,
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
        ProfileTile(
            profile = profile,
            contentFocusRequester = contentFocusRequester,
            onProfileSelected = onProfileSelected,
            focusRequester = profileFocusRequester,
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(HomeflixDimensions.WordmarkEdgePadding),
        )
    }
}

@Composable
private fun ProfileTile(
    profile: TvNavProfile,
    contentFocusRequester: FocusRequester,
    onProfileSelected: () -> Unit,
    focusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .focusProperties {
                    onEnter = {
                        if (!TvNavProfilePolicy.allowsEntry(requestedFocusDirection)) cancelFocusChange()
                    }
                }.focusGroup(),
    ) {
        TvFocusSurface(
            contentDescription = "Switch profile",
            onClick = onProfileSelected,
            appearance =
                TvFocusAppearance(
                    shape = CircleShape,
                    backgroundColor = HomeflixColors.GlassBackground,
                ),
            modifier =
                Modifier
                    .size(PROFILE_TILE_SIZE)
                    .then(focusRequester?.let(Modifier::focusRequester) ?: Modifier)
                    .focusProperties {
                        down = contentFocusRequester
                    },
        ) {
            ProfileAvatar(profile)
        }
    }
}

@Composable
private fun RailTiles(
    entries: List<TvNavEntry>,
    contentFocusRequester: FocusRequester,
    onEntrySelected: (String) -> Unit,
    selectedFocusRequester: FocusRequester?,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            modifier
                .padding(start = 20.dp)
                .width(NAV_RAIL_WIDTH)
                .verticalScroll(rememberScrollState())
                .focusProperties {
                    onEnter = {
                        if (!TvNavEntryPolicy.allowsEntry(requestedFocusDirection)) cancelFocusChange()
                    }
                }.focusGroup(),
    ) {
        entries.forEach { entry ->
            RailEntryTile(
                entry = entry,
                contentFocusRequester = contentFocusRequester,
                onEntrySelected = onEntrySelected,
                modifier =
                    if (entry.selected && selectedFocusRequester != null) {
                        Modifier.focusRequester(selectedFocusRequester)
                    } else {
                        Modifier
                    },
            )
        }
    }
}

@Composable
private fun RailEntryTile(
    entry: TvNavEntry,
    contentFocusRequester: FocusRequester,
    onEntrySelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    TvFocusSurface(
        contentDescription = entryDescription(entry),
        onClick = { onEntrySelected(entry.id) },
        appearance = TvFocusAppearance(shape = CircleShape),
        modifier =
            modifier
                .padding(vertical = ENTRY_SPACING / 2)
                .size(TILE_SIZE)
                .focusProperties {
                    right = contentFocusRequester
                },
    ) {
        Image(
            imageVector = entry.icon,
            contentDescription = null,
            colorFilter =
                ColorFilter.tint(
                    if (entry.selected) HomeflixColors.OnBackground else InactiveIcon,
                ),
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .size(ENTRY_ICON_SIZE),
        )
        if (entry.selected) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = SELECTED_UNDERLINE_BOTTOM)
                        .width(ENTRY_ICON_SIZE)
                        .height(SELECTED_UNDERLINE_HEIGHT)
                        .background(HomeflixColors.Focus),
            )
        }
    }
}

fun libraryNavEntries(
    libraries: List<LibrarySummary>,
    selectedId: String? = null,
    homeSelected: Boolean = false,
    searchSelected: Boolean = false,
): List<TvNavEntry> =
    listOf(
        TvNavEntry(
            id = TV_NAV_SEARCH_ENTRY_ID,
            label = "Search",
            icon = Icons.Filled.Search,
            selected = searchSelected,
        ),
        TvNavEntry(
            id = TV_NAV_HOME_ENTRY_ID,
            label = "Home",
            icon = Icons.Filled.Home,
            selected = homeSelected,
        ),
    ) +
        libraries.map { library ->
            TvNavEntry(
                id = library.id,
                label = library.name,
                icon = libraryNavIcon(library.collectionType, library.name),
                selected = library.id == selectedId,
            )
        }

fun libraryNavRouter(
    libraries: List<LibrarySummary>,
    onHomeSelected: () -> Unit,
    onLibrarySelected: (LibrarySummary) -> Unit,
    onSearchSelected: () -> Unit = {},
): (String) -> Unit =
    { entryId ->
        when {
            entryId == TV_NAV_SEARCH_ENTRY_ID -> onSearchSelected()
            entryId == TV_NAV_HOME_ENTRY_ID -> onHomeSelected()
            else -> libraries.firstOrNull { library -> library.id == entryId }?.let(onLibrarySelected)
        }
    }

fun libraryNavIcon(
    collectionType: String?,
    name: String = "",
): ImageVector =
    when {
        name.contains(ANIME_LIBRARY_KEYWORD, ignoreCase = true) -> AnimeNavIcon
        collectionType == "movies" -> Icons.Filled.Movie
        collectionType == "tvshows" -> Icons.Filled.Tv
        else -> Icons.Filled.VideoLibrary
    }

private fun entryDescription(entry: TvNavEntry): String = if (entry.selected) "${entry.label} selected" else entry.label

@Composable
private fun ProfileAvatar(profile: TvNavProfile) {
    if (profile.avatarUrl == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(HomeflixColors.AvatarStart),
        ) {
            Text(
                text = profile.name.firstOrNull()?.uppercase() ?: "H",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        return
    }

    SubcomposeAsyncImage(
        model = profile.avatarUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        loading = { Box(Modifier.fillMaxSize().background(HomeflixColors.AvatarStart)) },
        error = { Box(Modifier.fillMaxSize().background(HomeflixColors.AvatarStart)) },
        modifier = Modifier.fillMaxSize(),
    )
}

private val NAV_RAIL_WIDTH = 44.dp
private val RAIL_SCRIM_WIDTH = 150.dp
private const val RAIL_SCRIM_ALPHA = 0.15f
private const val INACTIVE_ICON_ALPHA = 0.72f
private val InactiveIcon = HomeflixColors.OnBackground.copy(alpha = INACTIVE_ICON_ALPHA)
private val TILE_SIZE = 34.dp
private val PROFILE_TILE_SIZE = 36.dp
private val ENTRY_ICON_SIZE = 22.dp
private val ENTRY_SPACING = 22.dp
private val SELECTED_UNDERLINE_HEIGHT = 2.dp
private val SELECTED_UNDERLINE_BOTTOM = 2.dp
