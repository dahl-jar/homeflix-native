package app.homeflix.tv.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private const val ICON_VIEWPORT = 24f
private const val ICON_STROKE_WIDTH = 2f
private val ICON_SIZE = 24.dp
private const val TORII_PATH = "M4 4q8 2 16 0M4 8h16m-8-3v3m6-3.5V20M6 4.5V20"

/**
 * Torii gate used for anime libraries.
 * Path data from Tabler Icons "torii" (MIT, https://github.com/tabler/tabler-icons).
 */
val AnimeNavIcon: ImageVector by lazy {
    ImageVector
        .Builder(
            name = "Torii",
            defaultWidth = ICON_SIZE,
            defaultHeight = ICON_SIZE,
            viewportWidth = ICON_VIEWPORT,
            viewportHeight = ICON_VIEWPORT,
        ).addPath(
            pathData = addPathNodes(TORII_PATH),
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = ICON_STROKE_WIDTH,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
}
