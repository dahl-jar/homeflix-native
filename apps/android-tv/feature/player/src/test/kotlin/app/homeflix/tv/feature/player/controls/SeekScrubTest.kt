package app.homeflix.tv.feature.player.controls

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SeekScrubTest {
    @Test
    fun `should step 10 seconds on discrete press`() {
        assertEquals(10.0, scrubStepSeconds(repeatCount = 0))
        assertEquals(10.0, scrubStepSeconds(repeatCount = 5))
    }

    @Test
    fun `should accelerate while held`() {
        assertEquals(30.0, scrubStepSeconds(repeatCount = 6))
        assertEquals(30.0, scrubStepSeconds(repeatCount = 15))
        assertEquals(60.0, scrubStepSeconds(repeatCount = 16))
    }

    @Test
    fun `should stack from pending target`() {
        val target =
            scrubTargetSeconds(
                pendingSeconds = 20.0,
                positionSeconds = 5.0,
                durationSeconds = 100.0,
                direction = 1,
                repeatCount = 0,
            )

        assertEquals(30.0, target)
    }

    @Test
    fun `should start from live position without pending target`() {
        val target =
            scrubTargetSeconds(
                pendingSeconds = null,
                positionSeconds = 50.0,
                durationSeconds = 100.0,
                direction = -1,
                repeatCount = 0,
            )

        assertEquals(40.0, target)
    }

    @Test
    fun `should clamp to duration and zero`() {
        val past =
            scrubTargetSeconds(
                pendingSeconds = null,
                positionSeconds = 95.0,
                durationSeconds = 100.0,
                direction = 1,
                repeatCount = 0,
            )
        val before =
            scrubTargetSeconds(
                pendingSeconds = null,
                positionSeconds = 4.0,
                durationSeconds = 100.0,
                direction = -1,
                repeatCount = 0,
            )

        assertEquals(100.0, past)
        assertEquals(0.0, before)
    }

    @Test
    fun `should treat unknown duration as open ended`() {
        val target =
            scrubTargetSeconds(
                pendingSeconds = null,
                positionSeconds = 40.0,
                durationSeconds = 0.0,
                direction = 1,
                repeatCount = 0,
            )

        assertEquals(50.0, target)
    }

    @Test
    fun `should flag near end`() {
        assertTrue(isNearEnd(positionSeconds = 85.0, durationSeconds = 100.0))
        assertTrue(isNearEnd(positionSeconds = 86.0, durationSeconds = 100.0))
        assertFalse(isNearEnd(positionSeconds = 84.0, durationSeconds = 100.0))
        assertFalse(isNearEnd(positionSeconds = 0.0, durationSeconds = 0.0))
    }
}
