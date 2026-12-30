package app.homeflix.tv.feature.player.display

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DecoderLimitsTest {
    @Test
    fun `should keep frame rate of selected decoder`() {
        val large = VideoDecoderCapability("hevc", 3840, 2160, 30, 40_000_000)
        val fast = VideoDecoderCapability("hevc", 1920, 1080, 120, 50_000_000)

        val selected = mergeDecoders(listOf(fast, large), "tv")

        assertEquals(listOf(large), selected)
        assertEquals(
            listOf(fast.copy(maxFrameRate = 60, maxBitrate = 35_000_000, hdFrameRate = 60)),
            mergeDecoders(listOf(fast), "AFTKRT"),
        )
    }
}
