package app.homeflix.tv.feature.player.controls

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import app.homeflix.tv.core.designsystem.HomeflixColors
import app.homeflix.tv.core.designsystem.TvFocusAppearance
import app.homeflix.tv.core.designsystem.TvFocusSurface
import app.homeflix.tv.feature.player.LOADING_TEXT_SIZE
import app.homeflix.tv.feature.player.session.PlaybackNotice
import kotlinx.coroutines.delay

private const val NOTICE_DURATION_MS = 4_000L
private val BUTTON_CORNER_RADIUS = 8.dp
private val BUTTON_HORIZONTAL_PADDING = 16.dp
private val BUTTON_VERTICAL_PADDING = 8.dp
private val PROMPT_BUTTON_HORIZONTAL_PADDING = 20.dp
private val PROMPT_BUTTON_VERTICAL_PADDING = 12.dp
private val PROMPT_BUTTON_SPACING = 12.dp
private val PROMPT_ICON_SIZE = 20.dp
private val PROMPT_ICON_SPACING = 8.dp
private const val BUTTON_FONT_SIZE = 14
private const val PROMPT_FONT_SIZE = 16
private const val COUNTDOWN_SWEEP_MS = 1_000
private val ButtonTextDark = Color(0xFF141414)
private val WatchCreditsBackground = Color.White.copy(alpha = 0.18f)
private val CountdownSweep = Color(0xFFB3B3B3)

@Composable
fun SkipSegmentButton(
    segment: SkipSegment,
    onSkip: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val label =
        when (segment.type) {
            SegmentType.INTRO -> "Skip Intro"
            SegmentType.RECAP -> "Skip Recap"
            SegmentType.OUTRO -> "Skip Outro"
        }
    OverlayPillButton(
        label = label,
        onClick = onSkip,
        modifier = modifier.focusRequester(focusRequester),
    )
}

@Composable
fun NextEpisodePrompt(
    view: NextEpisodeView,
    onPlayNext: () -> Unit,
    onCancel: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    if (view.nextEpisode == null) return
    val elapsedFraction = (view.totalSeconds - view.remainingSeconds).toFloat() / view.totalSeconds
    val sweep by
        animateFloatAsState(
            targetValue = elapsedFraction.coerceIn(0f, 1f),
            animationSpec = tween(COUNTDOWN_SWEEP_MS, easing = LinearEasing),
            label = "nextEpisodeSweep",
        )
    Row(horizontalArrangement = Arrangement.spacedBy(PROMPT_BUTTON_SPACING), modifier = modifier) {
        TvFocusSurface(
            contentDescription = "Watch Credits",
            onClick = onCancel,
            appearance =
                TvFocusAppearance(
                    shape = RoundedCornerShape(BUTTON_CORNER_RADIUS),
                    backgroundColor = WatchCreditsBackground,
                ),
        ) {
            PromptLabel(text = "Watch Credits", color = HomeflixColors.OnBackground, icon = false)
        }
        TvFocusSurface(
            contentDescription = "Next Episode",
            onClick = onPlayNext,
            appearance =
                TvFocusAppearance(
                    shape = RoundedCornerShape(BUTTON_CORNER_RADIUS),
                    backgroundColor = Color.White,
                    showFocusBorder = false,
                ),
            modifier = Modifier.focusRequester(focusRequester),
        ) {
            Box(modifier = Modifier.matchParentSize()) {
                Box(modifier = Modifier.fillMaxWidth(sweep).fillMaxHeight().background(CountdownSweep))
            }
            PromptLabel(text = "Next Episode", color = ButtonTextDark, icon = true)
        }
    }
}

@Composable
private fun PromptLabel(
    text: String,
    color: Color,
    icon: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier.padding(
                horizontal = PROMPT_BUTTON_HORIZONTAL_PADDING,
                vertical = PROMPT_BUTTON_VERTICAL_PADDING,
            ),
    ) {
        if (icon) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = color,
                modifier = Modifier.padding(end = PROMPT_ICON_SPACING).size(PROMPT_ICON_SIZE),
            )
        }
        Text(
            text = text,
            color = color,
            fontSize = PROMPT_FONT_SIZE.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun OverlayPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvFocusSurface(
        contentDescription = label,
        onClick = onClick,
        appearance =
            TvFocusAppearance(
                shape = RoundedCornerShape(BUTTON_CORNER_RADIUS),
                backgroundColor = Color.White,
                showFocusBorder = false,
            ),
        modifier = modifier,
    ) {
        Text(
            text = label,
            color = ButtonTextDark,
            fontSize = BUTTON_FONT_SIZE.sp,
            fontWeight = FontWeight.SemiBold,
            modifier =
                Modifier
                    .padding(horizontal = BUTTON_HORIZONTAL_PADDING, vertical = BUTTON_VERTICAL_PADDING),
        )
    }
}

@Composable
internal fun PlayerNotice(
    notice: PlaybackNotice?,
    dismiss: () -> Unit,
) {
    val message =
        when (notice) {
            PlaybackNotice.AUDIO_SWITCH_FAILED -> "Could not switch the audio track"
            null -> return
        }
    LaunchedEffect(notice) {
        delay(NOTICE_DURATION_MS)
        dismiss()
    }
    Text(
        text = message,
        color = Color.White,
        modifier =
            Modifier
                .background(Color.Black, RoundedCornerShape(BUTTON_CORNER_RADIUS))
                .padding(BUTTON_HORIZONTAL_PADDING, BUTTON_VERTICAL_PADDING),
    )
}

private val FAILURE_BUTTON_CORNER_RADIUS = 8.dp
private val FAILURE_BUTTON_HORIZONTAL_PADDING = 16.dp
private val FAILURE_BUTTON_VERTICAL_PADDING = 8.dp
private val FAILURE_STACK_SPACING = 24.dp
private val FAILURE_BUTTON_SPACING = 12.dp
private val FailureButtonText = Color(0xFF141414)

@Composable
internal fun PlayerFailure(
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
