package app.homeflix.tv.core.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

object TvSkeletonStyle {
    const val PULSE_MILLIS = 1100
    private const val DIM_ALPHA = 0.55f

    fun pulseAlpha(progress: Float): Float = DIM_ALPHA + (1f - DIM_ALPHA) * progress
}

@Composable
fun TvSkeletonBlock(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val progress =
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    tween(TvSkeletonStyle.PULSE_MILLIS, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "skeletonPulse",
        )
    Box(
        modifier =
            modifier
                .graphicsLayer { alpha = TvSkeletonStyle.pulseAlpha(progress.value) }
                .background(HomeflixColors.Surface),
    )
}
