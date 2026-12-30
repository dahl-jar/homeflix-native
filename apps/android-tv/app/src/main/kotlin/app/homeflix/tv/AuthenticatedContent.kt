package app.homeflix.tv

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.homeflix.tv.core.catalog.LibrarySummary
import app.homeflix.tv.core.session.StoredSession
import app.homeflix.tv.feature.auth.AuthScreen
import app.homeflix.tv.feature.auth.AuthenticatedUser
import app.homeflix.tv.feature.detail.DetailApi
import app.homeflix.tv.feature.detail.DetailGateway
import app.homeflix.tv.feature.home.HomeApi
import app.homeflix.tv.feature.home.HomeContent
import app.homeflix.tv.feature.home.HomeFocus
import app.homeflix.tv.feature.home.HomeGateway
import app.homeflix.tv.feature.home.HomeScreen
import app.homeflix.tv.feature.home.HomeViewer
import app.homeflix.tv.feature.library.LibraryApi
import app.homeflix.tv.feature.library.LibraryGateway
import app.homeflix.tv.feature.library.LibraryScreen
import app.homeflix.tv.feature.library.LibrarySession
import app.homeflix.tv.feature.player.PlayerApi
import app.homeflix.tv.feature.player.PlayerGateway
import app.homeflix.tv.feature.search.SearchSession
import app.homeflix.tv.feature.search.requests.SearchApi
import app.homeflix.tv.feature.search.requests.SearchGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PROFILE_IMAGE_QUALITY = 90

@Composable
internal fun AuthenticatedContent(
    runtime: AppRuntime,
    restoredSession: StoredSession?,
    homeGateway: HomeGateway?,
    libraryGateway: LibraryGateway?,
    detailGateway: DetailGateway?,
    ioDispatcher: CoroutineDispatcher,
    onChangeServer: () -> Unit = {},
    searchGateway: SearchGateway? = null,
) {
    var session by remember(runtime, restoredSession) { mutableStateOf(restoredSession) }
    val scope = rememberCoroutineScope()
    val activeSession = session

    if (activeSession == null) {
        AuthScreen(
            gateway = runtime.authGateway,
            onAuthenticated = { user ->
                scope.launch {
                    val storedSession = user.toStoredSession()
                    withContext(ioDispatcher) { runtime.sessionStore.save(storedSession) }
                    session = storedSession
                }
            },
        )
        return
    }

    SignedInContent(
        runtime = runtime,
        session = activeSession,
        homeGateway = homeGateway,
        libraryGateway = libraryGateway,
        detailGateway = detailGateway,
        searchGateway = searchGateway,
        ioDispatcher = ioDispatcher,
        onChangeServer = onChangeServer,
        onSignOut = {
            scope.launch {
                withContext(ioDispatcher) { runtime.sessionStore.clear() }
                session = null
            }
        },
    )
}

@Composable
private fun SignedInContent(
    runtime: AppRuntime,
    session: StoredSession,
    homeGateway: HomeGateway?,
    libraryGateway: LibraryGateway?,
    detailGateway: DetailGateway?,
    searchGateway: SearchGateway?,
    ioDispatcher: CoroutineDispatcher,
    onChangeServer: () -> Unit,
    onSignOut: () -> Unit,
) {
    val gateways =
        rememberGateways(runtime, session, homeGateway, libraryGateway, detailGateway, searchGateway, ioDispatcher)
    var detailStack by remember(session) { mutableStateOf(emptyList<String>()) }
    val openDetail: (String) -> Unit = { itemId -> detailStack = detailStack + itemId }
    var playerLaunch by remember(session) { mutableStateOf<PlayerLaunch?>(null) }
    val libraries = rememberLibraries(gateways.library, session.userId)
    var destination by remember(session) {
        mutableStateOf<AuthenticatedDestination>(AuthenticatedDestination.Home)
    }
    val browse = remember(session) { BrowseSession() }
    val viewer = runtime.viewer(session)

    playerLaunch?.let { activeLaunch ->
        PlayerDestination(
            gateway = gateways.player,
            mediaRequestHeaders = gateways.mediaRequestHeaders,
            server = runtime.server,
            userId = session.userId,
            launch = activeLaunch,
            onExit = { playerLaunch = null },
        )
        return
    }

    detailStack.lastOrNull()?.let { activeDetailItem ->
        DetailDestination(
            gateway = gateways.detail,
            userId = session.userId,
            itemId = activeDetailItem,
            viewer = viewer,
            libraries = libraries,
            onBack = { detailStack = detailStack.dropLast(1) },
            onDestinationSelected = { selected ->
                detailStack = emptyList()
                destination = selected
            },
            onMediaSelected = openDetail,
            onPlaySelected = { itemId -> playerLaunch = PlayerLaunch(itemId, fromStart = false) },
            onRestartSelected = { itemId -> playerLaunch = PlayerLaunch(itemId, fromStart = true) },
        )
        return
    }

    BaseDestination(
        destination = destination,
        runtime = runtime,
        userId = session.userId,
        viewer = viewer,
        libraries = libraries,
        homeGateway = gateways.home,
        libraryGateway = gateways.library,
        searchGateway = gateways.search,
        ioDispatcher = ioDispatcher,
        browse = browse,
        onDestinationSelected = { selected -> destination = selected },
        onMediaSelected = openDetail,
        onChangeServer = onChangeServer,
        onSignOut = onSignOut,
    )
}

@Composable
private fun rememberLibraries(
    gateway: LibraryGateway,
    userId: String,
): List<LibrarySummary> {
    var libraries by remember(gateway, userId) { mutableStateOf(emptyList<LibrarySummary>()) }
    LaunchedEffect(gateway, userId) {
        libraries = loadLibraries(gateway, userId)
    }
    return libraries
}

private class BrowseSession {
    val libraries = mutableMapOf<String, LibrarySession>()
    val home = HomeFocus()
    val search = SearchSession()
    var cache: HomeContent? = null
}

private class SignedInGateways(
    val home: HomeGateway,
    val library: LibraryGateway,
    val detail: DetailGateway,
    val search: SearchGateway,
    val player: PlayerGateway,
    val mediaRequestHeaders: Map<String, String>,
)

@Composable
private fun rememberGateways(
    runtime: AppRuntime,
    session: StoredSession,
    homeGateway: HomeGateway?,
    libraryGateway: LibraryGateway?,
    detailGateway: DetailGateway?,
    searchGateway: SearchGateway?,
    ioDispatcher: CoroutineDispatcher,
): SignedInGateways {
    val client =
        remember(runtime, session, ioDispatcher) {
            authenticatedClient(runtime, session, ioDispatcher)
        }
    val playerClient =
        remember(runtime, session, ioDispatcher) {
            playbackClient(runtime, session, ioDispatcher)
        }
    return remember(runtime, client, playerClient, homeGateway, libraryGateway, detailGateway, searchGateway) {
        SignedInGateways(
            home = homeGateway ?: HomeApi(baseUrl = runtime.server, client = client),
            library = libraryGateway ?: LibraryApi(baseUrl = runtime.server, client = client),
            detail = detailGateway ?: DetailApi(baseUrl = runtime.server, client = client),
            search = searchGateway ?: SearchApi(baseUrl = runtime.server, client = client),
            player = PlayerApi(baseUrl = runtime.server, client = playerClient),
            mediaRequestHeaders = playerClient.mediaRequestHeaders,
        )
    }
}

@Composable
private fun BaseDestination(
    destination: AuthenticatedDestination,
    runtime: AppRuntime,
    userId: String,
    viewer: HomeViewer,
    libraries: List<LibrarySummary>,
    homeGateway: HomeGateway,
    libraryGateway: LibraryGateway,
    searchGateway: SearchGateway,
    ioDispatcher: CoroutineDispatcher,
    browse: BrowseSession,
    onDestinationSelected: (AuthenticatedDestination) -> Unit,
    onMediaSelected: (String) -> Unit,
    onChangeServer: () -> Unit,
    onSignOut: () -> Unit,
) {
    val navigation = DestinationNavigation(viewer, onDestinationSelected)
    when (destination) {
        AuthenticatedDestination.Home ->
            HomeScreen(
                focus = browse.home,
                gateway = homeGateway,
                viewer = viewer,
                onMediaSelected = onMediaSelected,
                onProfileSelected = { onDestinationSelected(AuthenticatedDestination.Profile) },
                libraries = libraries,
                onLibrarySelected = navigation.onLibrarySelected,
                onSearchSelected = navigation.onSearchSelected,
                cachedContent = browse.cache,
                onContentLoaded = { browse.cache = it },
            )

        is AuthenticatedDestination.Library -> {
            BackHandler {
                onDestinationSelected(AuthenticatedDestination.Home)
            }
            LibraryScreen(
                session = browse.libraries.getOrPut(destination.library.id) { LibrarySession() },
                gateway = libraryGateway,
                userId = userId,
                library = destination.library,
                libraries = libraries,
                profile = navigation.profile,
                onHomeSelected = navigation.onHomeSelected,
                onLibrarySelected = navigation.onLibrarySelected,
                onMediaSelected = onMediaSelected,
                onProfileSelected = { onDestinationSelected(AuthenticatedDestination.Profile) },
                onSearchSelected = navigation.onSearchSelected,
            )
        }

        AuthenticatedDestination.Search ->
            SearchDestination(
                session = browse.search,
                gateway = searchGateway,
                userId = userId,
                libraries = libraries,
                navigation = navigation,
                onMediaSelected = onMediaSelected,
            )

        AuthenticatedDestination.Profile ->
            ProfileDestination(
                runtime = runtime,
                viewer = viewer,
                libraries = libraries,
                navigation = navigation,
                ioDispatcher = ioDispatcher,
                onChangeServer = onChangeServer,
                onSignOut = onSignOut,
            )
    }
}

private suspend fun loadLibraries(
    gateway: LibraryGateway,
    userId: String,
): List<LibrarySummary> =
    try {
        gateway.fetchLibraries(userId)
    } catch (failure: CancellationException) {
        throw failure
    } catch (_: Exception) {
        emptyList()
    }

private fun AuthenticatedUser.toStoredSession(): StoredSession =
    StoredSession(
        accessToken = accessToken,
        userId = userId,
        userName = userName,
        primaryImageTag = primaryImageTag,
    )

private fun AppRuntime.viewer(session: StoredSession): HomeViewer =
    HomeViewer(
        id = session.userId,
        name = session.userName,
        avatarUrl =
            session.primaryImageTag?.let { imageTag ->
                "${server.trimEnd('/')}/Users/${session.userId}/Images/Primary" +
                    "?tag=$imageTag&quality=$PROFILE_IMAGE_QUALITY"
            },
    )
