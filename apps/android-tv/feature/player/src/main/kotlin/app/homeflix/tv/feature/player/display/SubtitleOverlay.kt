package app.homeflix.tv.feature.player.display

import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView

@androidx.annotation.OptIn(UnstableApi::class)
internal fun homeflixSubtitleStyle(): CaptionStyleCompat =
    CaptionStyleCompat(
        Color.WHITE,
        Color.TRANSPARENT,
        Color.TRANSPARENT,
        CaptionStyleCompat.EDGE_TYPE_OUTLINE,
        Color.BLACK,
        null,
    )

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun SubtitleOverlay(
    cues: List<Cue>,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { context ->
            SubtitleView(context).apply {
                setStyle(homeflixSubtitleStyle())
                setUserDefaultTextSize()
            }
        },
        modifier = modifier,
        update = { subtitleView -> subtitleView.setCues(cues) },
    )
}
