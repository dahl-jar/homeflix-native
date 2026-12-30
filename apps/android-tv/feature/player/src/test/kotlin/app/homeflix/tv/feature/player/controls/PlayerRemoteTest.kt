package app.homeflix.tv.feature.player.controls

import androidx.compose.ui.input.key.Key
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PlayerRemoteTest {
    @Test
    fun `should close menu before hiding controls or leaving`() {
        val playing = PlaybackStatus.PLAYING

        assertEquals(BackAction.CLOSE_MENU, backAction(true, true, playing))
        assertEquals(BackAction.HIDE, backAction(false, true, playing))
        assertEquals(BackAction.EXIT, backAction(false, false, playing))
        assertEquals(BackAction.EXIT, backAction(false, true, PlaybackStatus.PAUSED))
    }

    @Test
    fun `should reserve horizontal keys for next prompt`() {
        assertNull(hiddenAction(Key.DirectionLeft, true, false))
        assertNull(hiddenAction(Key.DirectionRight, true, false))
        assertEquals(RemoteAction.REWIND, hiddenAction(Key.DirectionLeft, false, false))
        assertEquals(RemoteAction.FORWARD, hiddenAction(Key.DirectionRight, false, false))
    }

    @Test
    fun `should skip or reveal hidden controls`() {
        assertEquals(RemoteAction.SKIP, hiddenAction(Key.DirectionCenter, false, true))
        assertEquals(RemoteAction.SHOW, hiddenAction(Key.Enter, false, false))
        assertEquals(RemoteAction.SHOW, hiddenAction(Key.DirectionUp, false, true))
        assertEquals(RemoteAction.SHOW, hiddenAction(Key.DirectionDown, false, false))
        assertEquals(RemoteAction.TOGGLE, hiddenAction(Key.MediaPlayPause, false, true))
        assertNull(hiddenAction(Key.Back, false, false))
    }
}
