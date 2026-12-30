package app.homeflix.tv.feature.player.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import androidx.tv.material3.*
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.feature.player.session.PlaybackSnapshot
import androidx.compose.foundation.shape.CircleShape as ControlCircleShape

private val TIMELINE_HEIGHT = 4.dp
private val TIMELINE_FOCUS_HEIGHT = 24.dp
private val TIMELINE_THUMB_SIZE = 14.dp
private val TIMELINE_TEXT_SPACING = 8.dp
private const val TIME_FONT_SIZE = 13
private val TimelineTrack = Color.White.copy(alpha = 0.24f)
private val TimelineBuffer = Color.White.copy(alpha = 0.38f)

private fun timelineFraction(
    seconds: Double,
    durationSeconds: Double,
): Float = if (durationSeconds > 0) (seconds / durationSeconds).toFloat().coerceIn(0f, 1f) else 0f

@Composable
internal fun Timeline(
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
