package app.homeflix.tv.core.designsystem

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TvSkeletonStyleTest {
    @Test
    fun `should pulse between dim and full`() {
        assertEquals(0.55f, TvSkeletonStyle.pulseAlpha(progress = 0f))
        assertEquals(1f, TvSkeletonStyle.pulseAlpha(progress = 1f))
    }
}
