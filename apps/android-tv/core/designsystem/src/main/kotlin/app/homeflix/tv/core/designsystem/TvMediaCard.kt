package app.homeflix.tv.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import kotlin.math.roundToInt

@Composable
fun TvMediaCard(
    imageUrl: String?,
    playedPercentage: Float?,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvFocusSurface(
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
    ) {
        TvCardImage(imageUrl)
        playedPercentage?.let { percentage ->
            TvWatchedProgress(
                percentage = percentage,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
fun TvCardImage(imageUrl: String?) {
    if (imageUrl == null) {
        TvCardImageFallback()
    } else {
        val context = LocalPlatformContext.current
        val request =
            remember(context, imageUrl) {
                ImageRequest
                    .Builder(context)
                    .data(imageUrl)
                    .build()
            }
        var state by remember(imageUrl) { mutableStateOf(TvCardImageState.Loading) }

        Box(modifier = Modifier.fillMaxSize()) {
            when (state) {
                TvCardImageState.Loading -> TvSkeletonBlock(Modifier.fillMaxSize())
                TvCardImageState.Error -> TvCardImageFallback()
                TvCardImageState.Success -> Unit
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onLoading = { state = TvCardImageState.Loading },
                onSuccess = { state = TvCardImageState.Success },
                onError = { state = TvCardImageState.Error },
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = if (state == TvCardImageState.Success) 1f else 0f },
            )
        }
    }
}

private enum class TvCardImageState {
    Loading,
    Success,
    Error,
}

@Composable
private fun TvCardImageFallback() {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(HomeflixColors.Surface),
    )
}

@Composable
private fun TvWatchedProgress(
    percentage: Float,
    modifier: Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(PROGRESS_TRACK_HEIGHT)
                .semantics { contentDescription = "${percentage.roundToInt()}% watched" }
                .background(Color.White.copy(alpha = PROGRESS_TRACK_ALPHA)),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth((percentage / PERCENT_MAX).coerceIn(0f, 1f))
                    .background(HomeflixColors.Focus),
        )
    }
}

private const val PERCENT_MAX = 100f
private const val PROGRESS_TRACK_ALPHA = 0.32f
private val PROGRESS_TRACK_HEIGHT = 3.dp
