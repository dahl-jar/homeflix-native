package app.homeflix.tv.feature.player.display

import androidx.media3.common.Player
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class PlaybackDisplayModeTest {
    private val current = DisplayModeOption(1, 3840, 2160, 60f)
    private val fractional = current.copy(id = 2, refreshRate = 23.976025f)
    private val cinema = current.copy(id = 3, refreshRate = 24f)

    @Test
    fun `should distinguish fractional and integer cinema rates`() {
        val modes = listOf(current, cinema, fractional)
        assertEquals(fractional, matchingDisplayMode(23.976f, current, modes))
        assertEquals(cinema, matchingDisplayMode(24f, current, modes))
    }

    @Test
    fun `should not reduce resolution to match frame rate`() {
        val lowerResolution = cinema.copy(width = 1920, height = 1080)
        assertNull(matchingDisplayMode(24f, current, listOf(current, lowerResolution)))
    }

    @Test
    fun `should retain current display mode when cadence already matches`() {
        val thirty = current.copy(id = 4, refreshRate = 30f)
        assertEquals(current, matchingDisplayMode(30f, current, listOf(thirty, current)))
    }

    @Test
    fun `should prefer compatible seamless mode over nonseamless exact mode`() {
        val seamless = current.copy(id = 4, refreshRate = 48f)
        val baseline = current.copy(seamlessRefreshRates = listOf(48f))
        assertEquals(seamless, matchingDisplayMode(24f, baseline, listOf(current, cinema, seamless)))
    }

    @ParameterizedTest
    @ValueSource(floats = [-1f, 0f, 27f, Float.NaN, Float.POSITIVE_INFINITY])
    fun `should not guess mode for invalid or unsupported frame rate`(frameRate: Float) {
        assertNull(matchingDisplayMode(frameRate, current, listOf(current, cinema)))
    }

    @Test
    fun `should restore original preference without duplicate mode requests`() {
        val requests = mutableListOf<Int>()
        val controller = PlaybackDisplayModeController(7, current, listOf(current, cinema), requests::add)
        controller.match(24f)
        controller.match(24f)
        controller.playbackState(Player.STATE_READY)
        assertEquals(listOf(3), requests)
        controller.playbackState(Player.STATE_ENDED)
        assertEquals(listOf(3, 7), requests)
        controller.close()
        controller.match(24f)
        controller.close()
        assertEquals(listOf(3, 7, 3, 7), requests)
    }

    @Test
    fun `should restore display mode for unknown frame rate`() {
        val requests = mutableListOf<Int>()
        val controller = PlaybackDisplayModeController(0, current, listOf(current, cinema), requests::add)
        controller.match(24f)
        controller.match(-1f)
        assertEquals(listOf(3, 0), requests)
    }
}
