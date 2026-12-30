package app.homeflix.tv.feature.player.session

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlaybackStartGateTest {
    @Test
    fun `should defer play while held and start on release`() {
        val gate = PlaybackStartGate { true }
        gate.hold()

        assertTrue(gate.isHeld)
        assertFalse(gate.requestPlay())
        assertTrue(gate.release())
        assertFalse(gate.isHeld)
    }

    @Test
    fun `should keep paused when pause arrives before release`() {
        val gate = PlaybackStartGate { true }
        gate.hold()
        gate.requestPlay()

        gate.requestPause()

        assertFalse(gate.release())
        assertFalse(gate.intent)
    }

    @Test
    fun `should not start in background but keep the play intent`() {
        val gate = PlaybackStartGate { false }
        gate.hold()
        gate.requestPlay()

        assertFalse(gate.release())
        assertTrue(gate.intent)
    }

    @Test
    fun `should play immediately when not held`() {
        val gate = PlaybackStartGate { true }

        assertTrue(gate.requestPlay())
        assertFalse(gate.release())
    }
}
