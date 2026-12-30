package app.homeflix.tv.feature.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.tv.material3.*
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.core.designsystem.TvFocusStyle
import androidx.compose.foundation.shape.CircleShape as ControlCircleShape

private val TOP_BAR_PADDING = 24.dp
private val TOP_BAR_SPACING = 8.dp
private val ICON_BUTTON_SIZE = 54.dp
private val ICON_SIZE = 30.dp
private val PROMINENT_BUTTON_SIZE = 70.dp
private val PROMINENT_ICON_SIZE = 38.dp
private val BOTTOM_PADDING = 24.dp
private val BOTTOM_HORIZONTAL_PADDING = 40.dp
private val TIMELINE_HEIGHT = 4.dp
private val TIMELINE_FOCUS_HEIGHT = 24.dp
private val TIMELINE_THUMB_SIZE = 14.dp
private val TIMELINE_TEXT_SPACING = 8.dp
private val ACTION_BUTTON_WIDTH = 104.dp
private val ACTION_LABEL_SPACING = 5.dp
private val ACTION_ICON_SIZE = 24.dp
private val ACTION_ROW_TOP_SPACING = 4.dp
private val ACTION_BUTTON_VERTICAL_PADDING = 8.dp
private const val TITLE_FONT_SIZE = 17
private const val TIME_FONT_SIZE = 13
private const val ACTION_FONT_SIZE = 11
private const val FOCUS_MOTION_MILLIS = 240
private const val UNFOCUSED_ALPHA = 0.8f
private val ACTION_ICON_CIRCLE_SIZE = 40.dp
private val FocusedControlBackground = Color.White
private val FocusedControlContent = Color(0xFF141414)
private const val SCRIM_ALPHA = 0.34f
private val TimelineTrack = Color.White.copy(alpha = 0.24f)
private val TimelineBuffer = Color.White.copy(alpha = 0.38f)

data class PlayerActionCallbacks(
    val onExit: () -> Unit,
    val onTogglePlay: () -> Unit,
    val onScrub: (direction: Int, repeatCount: Int) -> Unit,
    val onCommitScrub: () -> Unit,
    val onToggleVideoContentMode: () -> Unit,
    val onOpenAudioMenu: () -> Unit,
    val onOpenSubtitleMenu: () -> Unit,
    val onOpenEpisodes: (() -> Unit)?,
    val onPlayNext: (() -> Unit)?,
)

@Composable
fun PlayerControlsPanel(
    item: PlayableItem,
    snapshot: PlaybackSnapshot,
    videoContentMode: VideoContentMode,
    callbacks: PlayerActionCallbacks,
    modifier: Modifier = Modifier,
    focusTarget: PlayerControlsFocus = PlayerControlsFocus.PLAY,
    scrubTargetSeconds: Double? = null,
) {
    val closeFocus = remember { FocusRequester() }
    val fillFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val timelineFocus = remember { FocusRequester() }
    LaunchedEffect(focusTarget) {
        val requester = if (focusTarget == PlayerControlsFocus.TIMELINE) timelineFocus else playFocus
        runCatching { requester.requestFocus() }
    }
    Box(modifier = modifier.fillMaxSize().background(Color.Black.copy(alpha = SCRIM_ALPHA))) {
        TopBar(
            item = item,
            videoContentMode = videoContentMode,
            onExit = callbacks.onExit,
            onToggleVideoContentMode = callbacks.onToggleVideoContentMode,
            closeFocus = closeFocus,
            fillFocus = fillFocus,
            playFocus = playFocus,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        CenterCluster(
            snapshot = snapshot,
            callbacks = callbacks,
            playFocus = playFocus,
            fillFocus = fillFocus,
            timelineFocus = timelineFocus,
            modifier = Modifier.align(Alignment.Center),
        )
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = BOTTOM_HORIZONTAL_PADDING)
                    .padding(bottom = BOTTOM_PADDING),
        ) {
            Timeline(
                snapshot = snapshot,
                scrubTargetSeconds = scrubTargetSeconds,
                focusRequester = timelineFocus,
                onScrub = callbacks.onScrub,
                onCommitScrub = callbacks.onCommitScrub,
            )
            ActionRow(
                item = item,
                hasMultipleAudioTracks = snapshot.tracks.audioTracks.size > 1,
                callbacks = callbacks,
                modifier = Modifier.padding(top = ACTION_ROW_TOP_SPACING),
            )
        }
    }
}

@Composable
private fun TopBar(
    item: PlayableItem,
    videoContentMode: VideoContentMode,
    onExit: () -> Unit,
    onToggleVideoContentMode: () -> Unit,
    closeFocus: FocusRequester,
    fillFocus: FocusRequester,
    playFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val videoContentIcon =
        if (videoContentMode == VideoContentMode.FILL) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TOP_BAR_SPACING),
        modifier = modifier.fillMaxWidth().padding(TOP_BAR_PADDING),
    ) {
        PlayerIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBackIos,
            contentDescription = "Close player",
            onClick = onExit,
            modifier =
                Modifier
                    .focusRequester(closeFocus)
                    .focusProperties {
                        right = fillFocus
                        down = playFocus
                    },
        )
        Text(
            text = item.name,
            color = HomeflixColors.OnBackground,
            fontSize = TITLE_FONT_SIZE.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        PlayerIconButton(
            icon = videoContentIcon,
            contentDescription = videoContentMode.actionLabel,
            onClick = onToggleVideoContentMode,
            modifier =
                Modifier
                    .focusRequester(fillFocus)
                    .focusProperties {
                        left = closeFocus
                        down = playFocus
                    },
        )
    }
}

@Composable
private fun CenterCluster(
    snapshot: PlaybackSnapshot,
    callbacks: PlayerActionCallbacks,
    playFocus: FocusRequester,
    fillFocus: FocusRequester,
    timelineFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val playing = snapshot.playWhenReady
    PlayerIconButton(
        icon = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
        contentDescription = if (playing) "Pause" else "Play",
        onClick = callbacks.onTogglePlay,
        prominent = true,
        modifier =
            modifier
                .focusRequester(playFocus)
                .focusProperties {
                    up = fillFocus
                    down = timelineFocus
                },
    )
}

private fun timelineFraction(
    seconds: Double,
    durationSeconds: Double,
): Float = if (durationSeconds > 0) (seconds / durationSeconds).toFloat().coerceIn(0f, 1f) else 0f

@Composable
private fun Timeline(
    snapshot: PlaybackSnapshot,
    scrubTargetSeconds: Double?,
    focusRequester: FocusRequester,
    onScrub: (direction: Int, repeatCount: Int) -> Unit,
    onCommitScrub: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val duration = snapshot.durationSeconds
    val progress = timelineFraction(snapshot.positionSeconds, duration)
    val buffered = timelineFraction(snapshot.bufferedSeconds, duration)
    val shownSeconds = scrubTargetSeconds ?: snapshot.positionSeconds
    val thumb = timelineFraction(shownSeconds, duration)
    var focused by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(
            contentAlignment = Alignment.CenterStart,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(TIMELINE_FOCUS_HEIGHT)
                    .semantics { contentDescription = "Playback position" }
                    .focusRequester(focusRequester)
                    .onFocusChanged { focused = it.isFocused }
                    .onKeyEvent { event -> handleTimelineKey(event, onScrub, onCommitScrub) }
                    .focusable(),
        ) {
            TimelineBar(progress = progress, buffered = buffered)
            if (focused) {
                Box(
                    modifier =
                        Modifier
                            .offset(x = maxWidth * thumb - TIMELINE_THUMB_SIZE / 2)
                            .size(TIMELINE_THUMB_SIZE)
                            .clip(ControlCircleShape)
                            .background(Color.White),
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth().padding(top = TIMELINE_TEXT_SPACING),
        ) {
            Text(
                text = formatPlaybackTime(shownSeconds),
                color = HomeflixColors.OnBackground,
                fontSize = TIME_FONT_SIZE.sp,
            )
            Text(
                text = formatPlaybackTime(snapshot.durationSeconds),
                color = HomeflixColors.Muted,
                fontSize = TIME_FONT_SIZE.sp,
            )
        }
    }
}

@Composable
private fun TimelineBar(
    progress: Float,
    buffered: Float,
) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(TIMELINE_HEIGHT)
                .clip(ControlCircleShape)
                .background(TimelineTrack),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth(fraction = buffered)
                    .height(TIMELINE_HEIGHT)
                    .background(TimelineBuffer),
        )
        Box(
            modifier =
                Modifier
                    .fillMaxWidth(fraction = progress)
                    .height(TIMELINE_HEIGHT)
                    .background(HomeflixColors.Focus),
        )
    }
}

private fun handleTimelineKey(
    event: KeyEvent,
    onScrub: (direction: Int, repeatCount: Int) -> Unit,
    onCommitScrub: () -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    return when (event.key) {
        Key.DirectionLeft -> {
            onScrub(-1, event.nativeKeyEvent.repeatCount)
            true
        }
        Key.DirectionRight -> {
            onScrub(1, event.nativeKeyEvent.repeatCount)
            true
        }
        Key.DirectionCenter, Key.Enter -> {
            onCommitScrub()
            true
        }
        else -> false
    }
}

@Composable
private fun ActionRow(
    item: PlayableItem,
    hasMultipleAudioTracks: Boolean,
    callbacks: PlayerActionCallbacks,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = modifier.fillMaxWidth(),
    ) {
        if (hasMultipleAudioTracks) {
            PlayerActionButton(
                icon = Icons.Filled.Audiotrack,
                label = "Audio",
                onClick = callbacks.onOpenAudioMenu,
            )
        }
        PlayerActionButton(
            icon = Icons.Filled.Subtitles,
            label = "Subtitles",
            onClick = callbacks.onOpenSubtitleMenu,
        )
        val onOpenEpisodes = callbacks.onOpenEpisodes
        if (item.type == "Episode" && onOpenEpisodes != null) {
            PlayerActionButton(
                icon = Icons.Filled.VideoLibrary,
                label = "Episodes",
                onClick = onOpenEpisodes,
            )
        }
        val onPlayNext = callbacks.onPlayNext
        if (onPlayNext != null) {
            PlayerActionButton(
                icon = Icons.Filled.SkipNext,
                label = "Next Episode",
                onClick = onPlayNext,
            )
        }
    }
}

@Composable
private fun PlayerIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    iconSize: Dp = ICON_SIZE,
) {
    val focusState = rememberPlayerFocusState()
    val focused = focusState.isFocused
    val scale by
        animateFloatAsState(
            targetValue = TvFocusStyle.scale(focused),
            animationSpec = tween(FOCUS_MOTION_MILLIS, easing = FastOutSlowInEasing),
            label = "playerIconFocus",
        )
    val background = if (focused) FocusedControlBackground else Color.Transparent
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(if (prominent) PROMINENT_BUTTON_SIZE else ICON_BUTTON_SIZE)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = if (focused) 1f else UNFOCUSED_ALPHA
                }.clip(ControlCircleShape)
                .background(background)
                .playerFocusableClick(
                    state = focusState,
                    contentDescription = contentDescription,
                    onClick = onClick,
                ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (focused) FocusedControlContent else HomeflixColors.OnBackground,
            modifier = Modifier.size(if (prominent) PROMINENT_ICON_SIZE else iconSize),
        )
    }
}

@Composable
private fun PlayerActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusState = rememberPlayerFocusState()
    val focused = focusState.isFocused
    val scale by
        animateFloatAsState(
            targetValue = TvFocusStyle.scale(focused),
            animationSpec = tween(FOCUS_MOTION_MILLIS, easing = FastOutSlowInEasing),
            label = "playerActionFocus",
        )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            modifier
                .width(ACTION_BUTTON_WIDTH)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = if (focused) 1f else UNFOCUSED_ALPHA
                }.playerFocusableClick(state = focusState, contentDescription = label, onClick = onClick)
                .padding(vertical = ACTION_BUTTON_VERTICAL_PADDING),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(ACTION_ICON_CIRCLE_SIZE)
                    .clip(ControlCircleShape)
                    .background(if (focused) FocusedControlBackground else Color.Transparent),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (focused) FocusedControlContent else HomeflixColors.OnBackground,
                modifier = Modifier.size(ACTION_ICON_SIZE),
            )
        }
        Text(
            text = label,
            color = HomeflixColors.OnBackground,
            fontSize = ACTION_FONT_SIZE.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.padding(top = ACTION_LABEL_SPACING),
        )
    }
}
