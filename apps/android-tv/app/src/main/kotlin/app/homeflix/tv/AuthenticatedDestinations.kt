package app.homeflix.tv

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import app.homeflix.tv.core.catalog.LibrarySummary
import app.homeflix.tv.core.designsystem.TvNavProfile
import app.homeflix.tv.feature.detail.DetailGateway
import app.homeflix.tv.feature.detail.DetailScreen
import app.homeflix.tv.feature.home.HomeViewer
import app.homeflix.tv.feature.player.PlayerGateway
import app.homeflix.tv.feature.player.PlayerScreen
import app.homeflix.tv.feature.profile.ProfileDetails
import app.homeflix.tv.feature.profile.ProfileScreen
import app.homeflix.tv.feature.profile.profileServerAddress
import app.homeflix.tv.feature.search.SearchScreen
import app.homeflix.tv.feature.search.SearchSession
import app.homeflix.tv.feature.search.requests.SearchGateway
import kotlinx.coroutines.CoroutineDispatcher

internal sealed interface AuthenticatedDestination {
    data object Home : AuthenticatedDestination

    data class Library(
        val library: LibrarySummary,
    ) : AuthenticatedDestination

    data object Profile : AuthenticatedDestination

    data object Search : AuthenticatedDestination
}

internal class DestinationNavigation(
    viewer: HomeViewer,
    private val onDestinationSelected: (AuthenticatedDestination) -> Unit,
) {
    val profile = TvNavProfile(name = viewer.name, avatarUrl = viewer.avatarUrl)
    val onHomeSelected = { onDestinationSelected(AuthenticatedDestination.Home) }
    val onSearchSelected = { onDestinationSelected(AuthenticatedDestination.Search) }
    val onProfileSelected = { onDestinationSelected(AuthenticatedDestination.Profile) }
    val onLibrarySelected = { library: LibrarySummary ->
        onDestinationSelected(AuthenticatedDestination.Library(library))
    }
}

internal data class PlayerLaunch(
    val itemId: String,
    val fromStart: Boolean,
)

@Composable
internal fun PlayerDestination(
    gateway: PlayerGateway,
    mediaRequestHeaders: Map<String, String>,
    server: String,
    userId: String,
    launch: PlayerLaunch,
    onExit: () -> Unit,
) {
    PlayerScreen(
        gateway = gateway,
        mediaRequestHeaders = mediaRequestHeaders,
        baseUrl = server,
        userId = userId,
        itemId = launch.itemId,
        fromStart = launch.fromStart,
        onExit = onExit,
    )
}

@Composable
internal fun DetailDestination(
    gateway: DetailGateway,
    userId: String,
    itemId: String,
    viewer: HomeViewer,
    libraries: List<LibrarySummary>,
    onBack: () -> Unit,
    onDestinationSelected: (AuthenticatedDestination) -> Unit,
    onMediaSelected: (String) -> Unit,
    onPlaySelected: (String) -> Unit,
    onRestartSelected: (String) -> Unit,
) {
    val navigation = DestinationNavigation(viewer, onDestinationSelected)
    BackHandler(onBack = onBack)
    DetailScreen(
        gateway = gateway,
        userId = userId,
        itemId = itemId,
        profile = navigation.profile,
        libraries = libraries,
        onHomeSelected = navigation.onHomeSelected,
        onLibrarySelected = navigation.onLibrarySelected,
        onProfileSelected = navigation.onProfileSelected,
        onMediaSelected = onMediaSelected,
        onPlaySelected = onPlaySelected,
        onRestartSelected = onRestartSelected,
        onSearchSelected = navigation.onSearchSelected,
    )
}

@Composable
internal fun SearchDestination(
    session: SearchSession,
    gateway: SearchGateway,
    userId: String,
    libraries: List<LibrarySummary>,
    navigation: DestinationNavigation,
    onMediaSelected: (String) -> Unit,
) {
    BackHandler(onBack = navigation.onHomeSelected)
    SearchScreen(
        session = session,
        gateway = gateway,
        userId = userId,
        profile = navigation.profile,
        libraries = libraries,
        onHomeSelected = navigation.onHomeSelected,
        onLibrarySelected = navigation.onLibrarySelected,
        onProfileSelected = navigation.onProfileSelected,
        onMediaSelected = onMediaSelected,
    )
}

@Composable
internal fun ProfileDestination(
    runtime: AppRuntime,
    viewer: HomeViewer,
    libraries: List<LibrarySummary>,
    navigation: DestinationNavigation,
    ioDispatcher: CoroutineDispatcher,
    onChangeServer: () -> Unit,
    onSignOut: () -> Unit,
) {
    BackHandler(onBack = navigation.onHomeSelected)
    ProfileScreen(
        details =
            ProfileDetails(
                name = viewer.name,
                avatarUrl = viewer.avatarUrl,
                serverAddress = profileServerAddress(runtime.server),
                appVersion = BuildConfig.VERSION_NAME,
            ),
        profile = navigation.profile,
        libraries = libraries,
        onHomeSelected = navigation.onHomeSelected,
        onLibrarySelected = navigation.onLibrarySelected,
        onSwitchProfile = onSignOut,
        onChangeServer = onChangeServer,
        onSearchSelected = navigation.onSearchSelected,
        ioDispatcher = ioDispatcher,
    )
}
