package app.homeflix.tv.feature.player.controls

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type

internal enum class BackAction { CLOSE_MENU, HIDE, EXIT }

internal enum class RemoteAction { REWIND, FORWARD, SHOW, SKIP, TOGGLE }

internal fun backAction(
    menuOpen: Boolean,
    controlsVisible: Boolean,
    status: PlaybackStatus,
): BackAction =
    when {
        menuOpen -> BackAction.CLOSE_MENU
        controlsVisible && status == PlaybackStatus.PLAYING -> BackAction.HIDE
        else -> BackAction.EXIT
    }

internal fun hiddenAction(
    key: Key,
    nextActive: Boolean,
    canSkip: Boolean,
): RemoteAction? =
    when (key) {
        Key.DirectionLeft -> if (nextActive) null else RemoteAction.REWIND
        Key.DirectionRight -> if (nextActive) null else RemoteAction.FORWARD
        Key.DirectionCenter, Key.Enter -> if (canSkip) RemoteAction.SKIP else RemoteAction.SHOW
        Key.DirectionUp, Key.DirectionDown -> RemoteAction.SHOW
        Key.MediaPlayPause -> RemoteAction.TOGGLE
        else -> null
    }

internal fun Modifier.playerRemote(
    controls: PlayerControlsState,
    nextActive: Boolean,
    skip: SkipSegmentsState,
    scrub: (Int, Int) -> Unit,
    toggle: () -> Unit,
): Modifier =
    onKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
        when (hiddenAction(event.key, nextActive, skip.activeSegment != null)) {
            RemoteAction.REWIND -> scrub(-1, event.nativeKeyEvent.repeatCount)
            RemoteAction.FORWARD -> scrub(1, event.nativeKeyEvent.repeatCount)
            RemoteAction.SHOW -> controls.show()
            RemoteAction.SKIP -> skip.skip()
            RemoteAction.TOGGLE -> toggle()
            null -> return@onKeyEvent false
        }
        true
    }
