package app.homeflix.tv.feature.player.display

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class VideoContentModeTest {
    @Test
    fun `should toggle between fit and fill modes`() {
        assertEquals(VideoContentMode.FILL, VideoContentMode.FIT.next())
        assertEquals(VideoContentMode.FIT, VideoContentMode.FILL.next())
    }
}
