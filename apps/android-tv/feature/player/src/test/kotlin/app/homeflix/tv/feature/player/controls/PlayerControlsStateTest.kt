package app.homeflix.tv.feature.player.controls

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class PlayerControlsStateTest {
    @Test
    fun `should hide controls on toggle`() {
        val controls = PlayerControlsState()

        controls.toggle(PlaybackStatus.PLAYING)

        assertFalse(controls.visible(PlaybackStatus.PLAYING))
    }

    @Test
    fun `should show hidden controls on toggle`() {
        val controls = PlayerControlsState()
        controls.hide()

        controls.toggle(PlaybackStatus.PLAYING)

        assertTrue(controls.visible(PlaybackStatus.PLAYING))
    }

    @Test
    fun `should reveal controls when paused`() {
        val controls = PlayerControlsState()
        controls.hide()

        val visible = controls.visible(PlaybackStatus.PAUSED)

        assertTrue(visible)
    }

    @ParameterizedTest
    @CsvSource(
        "PLAYING,false,false,true",
        "PLAYING,true,false,false",
        "PLAYING,false,true,false",
        "PAUSED,false,false,false",
    )
    fun `should schedule auto hide when eligible`(
        status: PlaybackStatus,
        hidden: Boolean,
        pinned: Boolean,
        expected: Boolean,
    ) {
        val controls = PlayerControlsState()
        if (hidden) controls.hide()
        controls.pinned = pinned

        val scheduled = controls.shouldAutoHide(status)

        assertEquals(expected, scheduled)
    }

    @Test
    fun `should refresh activity without changing focus or scrub`() {
        val controls = PlayerControlsState()
        controls.hide()
        controls.scrub(direction = 1, repeatCount = 0, positionSeconds = 5.0, durationSeconds = 100.0)
        val scrubRevision = controls.revision
        val activityRevision = controls.activityRevision

        controls.recordActivity()
        controls.recordActivity()

        assertEquals(activityRevision + 2, controls.activityRevision)
        assertEquals(scrubRevision, controls.revision)
        assertEquals(PlayerControlsFocus.TIMELINE, controls.focusTarget)
        assertEquals(15.0, controls.scrubTargetSeconds)
        assertTrue(controls.visible(PlaybackStatus.PLAYING))
    }

    @Test
    fun `should focus timeline and stack on scrub from hidden`() {
        val controls = PlayerControlsState()
        controls.hide()

        controls.scrub(direction = 1, repeatCount = 0, positionSeconds = 5.0, durationSeconds = 100.0)
        controls.scrub(direction = 1, repeatCount = 0, positionSeconds = 5.0, durationSeconds = 100.0)

        assertEquals(25.0, controls.scrubTargetSeconds)
        assertEquals(PlayerControlsFocus.TIMELINE, controls.focusTarget)
        assertTrue(controls.visible(PlaybackStatus.PLAYING))
    }

    @Test
    fun `should keep focus when scrubbing with controls visible`() {
        val controls = PlayerControlsState()

        controls.scrub(direction = 1, repeatCount = 0, positionSeconds = 5.0, durationSeconds = 100.0)

        assertEquals(15.0, controls.scrubTargetSeconds)
        assertEquals(PlayerControlsFocus.PLAY, controls.focusTarget)
    }

    @Test
    fun `should clear target when taken`() {
        val controls = PlayerControlsState()
        controls.scrub(direction = -1, repeatCount = 0, positionSeconds = 30.0, durationSeconds = 100.0)

        assertEquals(20.0, controls.takeScrubTarget())
        assertNull(controls.scrubTargetSeconds)
        assertNull(controls.takeScrubTarget())
    }

    @Test
    fun `should drop target on hide`() {
        val controls = PlayerControlsState()
        controls.scrub(direction = 1, repeatCount = 0, positionSeconds = 30.0, durationSeconds = 100.0)

        controls.hide()

        assertNull(controls.scrubTargetSeconds)
    }

    @Test
    fun `should reset focus to play on show`() {
        val controls = PlayerControlsState()
        controls.hide()
        controls.scrub(direction = 1, repeatCount = 0, positionSeconds = 30.0, durationSeconds = 100.0)
        val revision = controls.revision

        controls.show()

        assertEquals(PlayerControlsFocus.PLAY, controls.focusTarget)
        assertNotEquals(revision, controls.revision)
    }
}
