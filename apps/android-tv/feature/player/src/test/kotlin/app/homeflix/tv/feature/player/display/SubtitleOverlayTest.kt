package app.homeflix.tv.feature.player.display

import android.graphics.Color
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@androidx.annotation.OptIn(UnstableApi::class)
class SubtitleOverlayTest {
    @Test
    fun `should render text without opaque background boxes`() {
        val style = homeflixSubtitleStyle()

        assertEquals(Color.WHITE, style.foregroundColor)
        assertEquals(Color.TRANSPARENT, style.backgroundColor)
        assertEquals(Color.TRANSPARENT, style.windowColor)
        assertEquals(CaptionStyleCompat.EDGE_TYPE_OUTLINE, style.edgeType)
        assertEquals(Color.BLACK, style.edgeColor)
    }
}
