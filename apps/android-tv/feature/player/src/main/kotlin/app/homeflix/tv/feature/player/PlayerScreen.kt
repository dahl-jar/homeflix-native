package app.homeflix.tv.feature.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.compose.ContentFrame
import androidx.tv.material3.Text
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.core.designsystem.TvFocusAppearance
import app.homeflix.tv.core.designsystem.TvFocusSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val AUTO_HIDE_DELAY_MS = 3_500L
private const val COUNTDOWN_TICK_MS = 1_000L
private const val TICKS_PER_SECOND = 10_000_000L
private val OVERLAY_MARGIN = 48.dp
private const val LOADING_TEXT_SIZE = 16
private val FAILURE_BUTTON_CORNER_RADIUS = 8.dp
private val FAILURE_BUTTON_HORIZONTAL_PADDING = 16.dp
private val FAILURE_BUTTON_VERTICAL_PADDING = 8.dp
private val FAILURE_STACK_SPACING = 24.dp
private val FAILURE_BUTTON_SPACING = 12.dp
private val FailureButtonText = Color(0xFF141414)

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
                key(current.item.id) {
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player =
        remember(mediaRequestHeaders) {
            val dataSourceFactory =
                DefaultHttpDataSource
                    .Factory()
                    .setDefaultRequestProperties(mediaRequestHeaders)
            val loadControl = playbackLoadControl(playbackBufferBudget(Runtime.getRuntime().maxMemory()))
            ExoPlayer
                .Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .setLoadControl(loadControl)
                .build()
        }
    val runtime =
        remember {
            val deviceProfile = tvDeviceProfile(probeTvMediaCapabilities(context))
            val negotiator =
                PlaybackNegotiator(
                    gateway = gateway,
                    deviceProfile = deviceProfile,
                    baseUrl = baseUrl,
                    watcherFactory = PipelineProgressWatcher(gateway, scope),
                )
            val pipeline = negotiator.createPipeline(item)
            PlaybackRuntime(
                scope = scope,
                dependencies =
                    PlaybackRuntimeDependencies(
                        negotiate = negotiator::negotiate,
                        bindPlayer =
                            ExoPlayerAdapter(player, scope) {
                                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                            }::bind,
                        createReporter = { reporterContext -> PlaybackSessionReporter(gateway, reporterContext) },
                        telemetry = PlaybackTelemetry(gateway = gateway, pipeline = pipeline, scope = scope),
                        pipeline = pipeline,
                        monitoring = PlaybackRuntimeMonitoring(memoryUsage = ::capturePlaybackMemoryUsage),
                    ),
                request =
                    PlaybackStartRequest(
                        item = item,
                        userId = userId,
                        startTimeTicks = item.resumePositionTicks,
                    ),
            )
        }
    PausePlaybackInBackground(player)
    MatchPlaybackFrameRate(player)
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    LaunchedEffect(runtime) { runtime.start() }

    val snapshot by runtime.snapshot.collectAsState()
    val controls = remember { PlayerControlsState() }
    var videoContentMode by remember { mutableStateOf(VideoContentMode.FIT) }
    var menu by remember { mutableStateOf<TrackMenuKind?>(null) }
    var episodeMenuOpen by remember { mutableStateOf(false) }
    var seriesEpisodes by remember { mutableStateOf<List<PlayableItem>>(emptyList()) }

    val exit: () -> Unit = {
        scope.launch {
            runtime.stop()
            onExit()
        }
    }
    val skip = rememberSkipSegments(gateway, item, snapshot, runtime)
    val nextEpisode =
        rememberNextEpisode(
            gateway = gateway,
            userId = userId,
            item = item,
            snapshot = snapshot,
            activeSegment = skip.activeSegment,
            onAdvance = onAdvance,
            onFinished = onExit,
            runtime = runtime,
            scope = scope,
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
        when {
            menuOpen -> {
                menu = null
                episodeMenuOpen = false
                controls.show()
            }
            controlsVisible && snapshot.status == PlaybackStatus.PLAYING -> controls.hide()
            else -> exit()
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) controls.recordActivity()
                    false
                }.onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || controlsVisible || menuOpen) {
                        false
                    } else {
                        when (event.key) {
                            Key.DirectionLeft, Key.DirectionRight -> {
                                if (nextActive) {
                                    false
                                } else {
                                    val direction = if (event.key == Key.DirectionLeft) -1 else 1
                                    scrub(direction, event.nativeKeyEvent.repeatCount)
                                    true
                                }
                            }
                            Key.DirectionCenter, Key.Enter -> {
                                if (activeSkip != null) skip.skip() else controls.show()
                                true
                            }
                            Key.DirectionDown, Key.DirectionUp -> {
                                controls.show()
                                true
                            }
                            Key.MediaPlayPause -> {
                                runtime.togglePlayback()
                                true
                            }
                            else -> false
                        }
                    }
                }.focusRequester(rootFocus)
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
                callbacks =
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
                                    scope.launch {
                                        runtime.stop()
                                        onAdvance(next)
                                    }
                                }
                            },
                    ),
            )
        }

        val overlayFree = !menuOpen && !snapshot.pipeline.visible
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
                        scope.launch {
                            runtime.stop()
                            onAdvance(episode)
                        }
                    }
                },
            )
        }

        PipelineOverlay(
            itemName = if (item.type == "Episode") item.seriesName ?: item.name else item.name,
            backdropUrl = item.backdropUrl,
            progress = snapshot.pipeline,
        )
    }
}

private class SkipSegmentsState(
    val activeSegment: SkipSegment?,
    val skip: () -> Unit,
)

@Composable
private fun rememberSkipSegments(
    gateway: PlayerGateway,
    item: PlayableItem,
    snapshot: PlaybackSnapshot,
    runtime: PlaybackRuntime,
): SkipSegmentsState {
    var segments by remember(item.id) { mutableStateOf<List<SkipSegment>>(emptyList()) }
    var dismissedIds by remember(item.id) { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(item.id) {
        refreshSkipSegments(
            fetch = { gateway.mediaSegments(item.id) },
            onSegments = { segments = it },
        )
    }
    val positionTicks = (snapshot.positionSeconds * TICKS_PER_SECOND).toLong()
    val active = activeSegment(segments, positionTicks, dismissedIds)
    return SkipSegmentsState(
        activeSegment = active,
        skip = {
            if (active != null) {
                runtime.seekTo(active.endTicks.toDouble() / TICKS_PER_SECOND)
                dismissedIds = dismissedIds + active.id
            }
        },
    )
}

private class NextEpisodeUiState(
    val view: NextEpisodeView,
    val playNext: () -> Unit,
    val cancel: () -> Unit,
)

@Composable
private fun rememberNextEpisode(
    gateway: PlayerGateway,
    userId: String,
    item: PlayableItem,
    snapshot: PlaybackSnapshot,
    activeSegment: SkipSegment?,
    onAdvance: (PlayableItem) -> Unit,
    onFinished: () -> Unit,
    runtime: PlaybackRuntime,
    scope: CoroutineScope,
): NextEpisodeUiState {
    var next by remember { mutableStateOf<PlayableItem?>(null) }
    var lookupComplete by remember { mutableStateOf(false) }
    LaunchedEffect(item.id) {
        val seriesId = item.seriesId
        if (item.type == "Episode" && seriesId != null) {
            next =
                try {
                    selectFollowingEpisode(
                        gateway.followingEpisodes(userId, seriesId, item.id),
                        item.id,
                    )
                } catch (_: Exception) {
                    null
                }
        }
        lookupComplete = true
    }
    val countdown =
        remember(next) {
            NextEpisodeCountdown(
                itemId = item.id,
                nextEpisode = next,
                onAdvance = { episode ->
                    scope.launch {
                        runtime.stop()
                        onAdvance(episode)
                    }
                },
            )
        }
    var view by
        remember(countdown) {
            mutableStateOf(NextEpisodeView(active = false, remainingSeconds = 0, nextEpisode = next))
        }
    val outroId = activeSegment?.takeIf { isFinalOutro(it, snapshot.durationSeconds) }?.id
    val ended = snapshot.status == PlaybackStatus.ENDED
    val nearEnd = isNearEnd(snapshot.positionSeconds, snapshot.durationSeconds)
    LaunchedEffect(countdown, outroId, ended, nearEnd) {
        view = countdown.update(activeSegmentOutroId = outroId, ended = ended, nearEnd = nearEnd)
        while (view.active && view.remainingSeconds > 0) {
            delay(COUNTDOWN_TICK_MS)
            view = countdown.tick()
        }
    }
    LaunchedEffect(ended, lookupComplete, next) {
        if (ended && lookupComplete && next == null) onFinished()
    }
    return NextEpisodeUiState(
        view = view,
        playNext = { countdown.playNext() },
        cancel = {
            countdown.cancel()
            view = countdown.update(activeSegmentOutroId = outroId, ended = ended, nearEnd = nearEnd)
        },
    )
}

@Composable
private fun PlayerFailure(
    reason: String,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FAILURE_STACK_SPACING),
        modifier = modifier,
    ) {
        Text(
            text = reason,
            color = HomeflixColors.OnBackground,
            fontSize = LOADING_TEXT_SIZE.sp,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(FAILURE_BUTTON_SPACING),
        ) {
            PlayerFailureButton(label = "Retry", onClick = onRetry)
            PlayerFailureButton(label = "Back", onClick = onBack)
        }
    }
}

@Composable
private fun PlayerFailureButton(
    label: String,
    onClick: () -> Unit,
) {
    TvFocusSurface(
        contentDescription = label,
        onClick = onClick,
        appearance =
            TvFocusAppearance(
                shape = RoundedCornerShape(FAILURE_BUTTON_CORNER_RADIUS),
                backgroundColor = Color.White,
            ),
    ) {
        Text(
            text = label,
            color = FailureButtonText,
            fontSize = LOADING_TEXT_SIZE.sp,
            modifier =
                Modifier.padding(
                    horizontal = FAILURE_BUTTON_HORIZONTAL_PADDING,
                    vertical = FAILURE_BUTTON_VERTICAL_PADDING,
                ),
        )
    }
}
