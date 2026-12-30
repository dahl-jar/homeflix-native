package app.homeflix.tv.feature.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.Text
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.feature.player.controls.BackAction
import app.homeflix.tv.feature.player.controls.EpisodeMenuSheet
import app.homeflix.tv.feature.player.controls.NextEpisodePrompt
import app.homeflix.tv.feature.player.controls.NextEpisodeUiState
import app.homeflix.tv.feature.player.controls.PlayerActionCallbacks
import app.homeflix.tv.feature.player.controls.PlayerControlsFocus
import app.homeflix.tv.feature.player.controls.PlayerControlsPanel
import app.homeflix.tv.feature.player.controls.PlayerControlsState
import app.homeflix.tv.feature.player.controls.PlayerFailure
import app.homeflix.tv.feature.player.controls.PlayerNotice
import app.homeflix.tv.feature.player.controls.SCRUB_COMMIT_DELAY_MS
import app.homeflix.tv.feature.player.controls.SkipSegmentButton
import app.homeflix.tv.feature.player.controls.SkipSegmentsState
import app.homeflix.tv.feature.player.controls.TrackMenuKind
import app.homeflix.tv.feature.player.controls.TrackMenuSheet
import app.homeflix.tv.feature.player.controls.activeSegment
import app.homeflix.tv.feature.player.controls.backAction
import app.homeflix.tv.feature.player.controls.playerRemote
import app.homeflix.tv.feature.player.controls.rememberNextEpisode
import app.homeflix.tv.feature.player.controls.rememberSkipSegments
import app.homeflix.tv.feature.player.controls.scrubTargetSeconds
import app.homeflix.tv.feature.player.display.MatchPlaybackFrameRate
import app.homeflix.tv.feature.player.display.PipelineOverlay
import app.homeflix.tv.feature.player.display.SubtitleOverlay
import app.homeflix.tv.feature.player.display.VideoContentMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val AUTO_HIDE_DELAY_MS = 3_500L
private val OVERLAY_MARGIN = 48.dp
internal const val LOADING_TEXT_SIZE = 16

private sealed interface PlayerBootstrap {
    data object Loading : PlayerBootstrap

    data object Failed : PlayerBootstrap

    data class Ready(
        val item: PlayableItem,
    ) : PlayerBootstrap
}

@Composable
private fun KeepPlayerScreenOn() {
    val hostView = LocalView.current
    DisposableEffect(hostView) {
        val previousKeepScreenOn = hostView.keepScreenOn
        hostView.keepScreenOn = true
        onDispose { hostView.keepScreenOn = previousKeepScreenOn }
    }
}

@Composable
fun PlayerScreen(
    gateway: PlayerGateway,
    baseUrl: String,
    mediaRequestHeaders: Map<String, String> = emptyMap(),
    userId: String,
    itemId: String,
    onExit: () -> Unit,
    fromStart: Boolean = false,
) {
    KeepPlayerScreenOn()
    var bootstrap by remember { mutableStateOf<PlayerBootstrap>(PlayerBootstrap.Loading) }
    var retryToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(itemId, retryToken) {
        bootstrap = PlayerBootstrap.Loading
        bootstrap =
            try {
                val item = gateway.fetchItem(userId, itemId)
                val playable =
                    if (item.type == "Series") {
                        gateway.nextUpEpisode(userId, item.id) ?: error("series has no playable episode")
                    } else {
                        item
                    }
                PlayerBootstrap.Ready(
                    if (fromStart) playable.copy(resumePositionTicks = 0) else playable,
                )
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                PlayerBootstrap.Failed
            }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        when (val current = bootstrap) {
            PlayerBootstrap.Loading -> {
                BackHandler(onBack = onExit)
                Text(
                    text = "Preparing playback",
                    color = HomeflixColors.Muted,
                    fontSize = LOADING_TEXT_SIZE.sp,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            PlayerBootstrap.Failed -> {
                BackHandler(onBack = onExit)
                PlayerFailure(
                    reason = "Playback could not be prepared",
                    onRetry = { retryToken += 1 },
                    onBack = onExit,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            is PlayerBootstrap.Ready ->
                key(current.item.id, gateway, baseUrl, mediaRequestHeaders, userId, LocalLifecycleOwner.current) {
                    PlayerPlayback(
                        gateway = gateway,
                        baseUrl = baseUrl,
                        mediaRequestHeaders = mediaRequestHeaders,
                        userId = userId,
                        item = current.item,
                        onAdvance = { next -> bootstrap = PlayerBootstrap.Ready(next) },
                        onExit = onExit,
                    )
                }
        }
    }
}

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Suppress("LongMethod", "CyclomaticComplexMethod")
private fun PlayerPlayback(
    gateway: PlayerGateway,
    baseUrl: String,
    mediaRequestHeaders: Map<String, String>,
    userId: String,
    item: PlayableItem,
    onAdvance: (PlayableItem) -> Unit,
    onExit: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val session = rememberPlayerSession(gateway, baseUrl, mediaRequestHeaders, userId, item)
    val player = session.player
    val runtime = session.runtime
    PausePlaybackInBackground(player)
    MatchPlaybackFrameRate(player)
    val snapshot by runtime.snapshot.collectAsState()
    val controls = remember { PlayerControlsState() }
    var videoContentMode by remember { mutableStateOf(VideoContentMode.FIT) }
    var menu by remember { mutableStateOf<TrackMenuKind?>(null) }
    var episodeMenuOpen by remember { mutableStateOf(false) }
    var seriesEpisodes by remember { mutableStateOf<List<PlayableItem>>(emptyList()) }

    val navigation = remember { PlayerExit(scope) { runtime.stop() } }
    val exit: () -> Unit = { navigation.leave(onExit) }
    val advance: (PlayableItem) -> Unit = { next -> navigation.leave { onAdvance(next) } }
    val skip = rememberSkipSegments(gateway, item, snapshot, runtime)
    val nextEpisode =
        rememberNextEpisode(
            gateway = gateway,
            userId = userId,
            item = item,
            snapshot = snapshot,
            activeSegment = skip.activeSegment,
            onAdvance = advance,
            onFinished = exit,
        )

    val controlsVisible = controls.visible(snapshot.status) && !snapshot.pipeline.visible
    val menuOpen = menu != null || episodeMenuOpen
    val activeSkip = skip.activeSegment
    val nextActive = nextEpisode.view.active
    LaunchedEffect(menuOpen) { controls.pinned = menuOpen }
    LaunchedEffect(snapshot.status, controlsVisible, controls.pinned, controls.revision, controls.activityRevision) {
        if (controlsVisible && controls.shouldAutoHide(snapshot.status)) {
            delay(AUTO_HIDE_DELAY_MS)
            controls.hide()
        }
    }
    LaunchedEffect(controls.scrubTargetSeconds, controls.revision) {
        if (controls.scrubTargetSeconds == null) return@LaunchedEffect
        delay(SCRUB_COMMIT_DELAY_MS)
        controls.takeScrubTarget()?.let(runtime::seekTo)
    }

    val rootFocus = remember { FocusRequester() }
    val skipFocus = remember { FocusRequester() }
    val nextFocus = remember { FocusRequester() }
    LaunchedEffect(controlsVisible, menuOpen, activeSkip?.id, nextActive) {
        val target =
            when {
                menuOpen -> null
                nextActive -> nextFocus
                controlsVisible -> null
                activeSkip != null -> skipFocus
                else -> rootFocus
            }
        target?.let { requester -> runCatching { requester.requestFocus() } }
    }

    val togglePlay: () -> Unit = {
        runtime.togglePlayback()
        controls.show()
    }
    val scrub: (Int, Int) -> Unit = { direction, repeatCount ->
        controls.scrub(direction, repeatCount, snapshot.positionSeconds, snapshot.durationSeconds)
    }
    BackHandler {
        when (backAction(menuOpen, controlsVisible, snapshot.status)) {
            BackAction.CLOSE_MENU -> {
                menu = null
                episodeMenuOpen = false
                controls.show()
            }
            BackAction.HIDE -> controls.hide()
            BackAction.EXIT -> exit()
        }
    }

    val remote =
        if (controlsVisible ||
            menuOpen
        ) {
            Modifier
        } else {
            Modifier.playerRemote(controls, nextActive, skip, scrub, runtime::togglePlayback)
        }
    val callbacks =
        PlayerActionCallbacks(
            onExit = exit,
            onTogglePlay = togglePlay,
            onScrub = scrub,
            onCommitScrub = {
                val target = controls.takeScrubTarget()
                if (target != null) {
                    runtime.seekTo(target)
                    controls.show(PlayerControlsFocus.TIMELINE)
                } else {
                    togglePlay()
                }
            },
            onToggleVideoContentMode = {
                videoContentMode = videoContentMode.next()
                controls.show()
            },
            onOpenAudioMenu = { menu = TrackMenuKind.AUDIO },
            onOpenSubtitleMenu = { menu = TrackMenuKind.SUBTITLES },
            onOpenEpisodes =
                if (item.type == "Episode" && item.seriesId != null) {
                    {
                        episodeMenuOpen = true
                        scope.launch {
                            seriesEpisodes =
                                try {
                                    gateway.seriesEpisodes(userId, item.seriesId, item.id)
                                } catch (_: Exception) {
                                    emptyList()
                                }
                        }
                    }
                } else {
                    null
                },
            onPlayNext =
                nextEpisode.view.nextEpisode?.let { next ->
                    {
                        advance(next)
                    }
                },
        )

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) controls.recordActivity()
                    false
                }.then(remote)
                .focusRequester(rootFocus)
                .focusable(),
    ) {
        ContentFrame(
            player = player,
            contentScale = videoContentMode.contentScale,
            modifier = Modifier.fillMaxSize().alpha(if (snapshot.pipeline.videoVisible) 1f else 0f),
        )
        SubtitleOverlay(
            cues = snapshot.subtitleCues,
            modifier = Modifier.fillMaxSize(),
        )

        if (controlsVisible && !menuOpen) {
            PlayerControlsPanel(
                item = item,
                snapshot = snapshot,
                videoContentMode = videoContentMode,
                focusTarget = controls.focusTarget,
                scrubTargetSeconds = controls.scrubTargetSeconds,
                callbacks = callbacks,
            )
        }

        EpisodePrompts(skip, skipFocus, nextEpisode, nextFocus, menuOpen, !menuOpen && !snapshot.pipeline.visible)

        val openMenu = menu
        if (openMenu != null) {
            TrackMenuSheet(
                kind = openMenu,
                tracks = snapshot.tracks,
                onSelectAudio = { track ->
                    menu = null
                    controls.show()
                    scope.launch { runtime.selectAudioTrack(track) }
                },
                onSelectSubtitle = { track ->
                    menu = null
                    controls.show()
                    scope.launch { runtime.selectSubtitleTrack(track) }
                },
            )
        }

        if (episodeMenuOpen) {
            EpisodeMenuSheet(
                currentItemId = item.id,
                seriesName = item.seriesName,
                episodes = seriesEpisodes,
                onSelect = { episode ->
                    episodeMenuOpen = false
                    if (episode.id != item.id) {
                        advance(episode)
                    }
                },
            )
        }

        PipelineOverlay(
            itemName = if (item.type == "Episode") item.seriesName ?: item.name else item.name,
            backdropUrl = item.backdropUrl,
            progress = snapshot.pipeline,
        )
        Box(Modifier.align(Alignment.TopCenter).padding(OVERLAY_MARGIN)) {
            PlayerNotice(snapshot.notice, runtime::dismissNotice)
        }
    }
}

@Composable
private fun BoxScope.EpisodePrompts(
    skip: SkipSegmentsState,
    skipFocus: FocusRequester,
    nextEpisode: NextEpisodeUiState,
    nextFocus: FocusRequester,
    menuOpen: Boolean,
    overlayFree: Boolean,
) {
    val activeSkip = skip.activeSegment
    val nextActive = nextEpisode.view.active
    val skipVisible = overlayFree && !nextActive
    if (activeSkip != null && skipVisible) {
        SkipSegmentButton(
            segment = activeSkip,
            onSkip = skip.skip,
            focusRequester = skipFocus,
            modifier = Modifier.align(Alignment.BottomEnd).padding(OVERLAY_MARGIN),
        )
    }

    if (nextActive && !menuOpen) {
        NextEpisodePrompt(
            view = nextEpisode.view,
            onPlayNext = nextEpisode.playNext,
            onCancel = nextEpisode.cancel,
            focusRequester = nextFocus,
            modifier = Modifier.align(Alignment.BottomEnd).padding(OVERLAY_MARGIN),
        )
    }
}
