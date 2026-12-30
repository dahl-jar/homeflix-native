package app.homeflix.tv.feature.player.controls

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class PlayerControlsFocus {
    PLAY,
    TIMELINE,
}

@Stable
class PlayerControlsState {
    private var hidden by mutableStateOf(false)

    var revision by mutableIntStateOf(0)
        private set

    var activityRevision by mutableIntStateOf(0)
        private set

    var pinned by mutableStateOf(false)

    var focusTarget by mutableStateOf(PlayerControlsFocus.PLAY)
        private set

    var scrubTargetSeconds by mutableStateOf<Double?>(null)
        private set

    fun visible(status: PlaybackStatus): Boolean = status != PlaybackStatus.PLAYING || !hidden

    fun shouldAutoHide(status: PlaybackStatus): Boolean =
        shouldScheduleAutoHide(status, hidden = hidden, pinned = pinned)

    fun show(focus: PlayerControlsFocus = PlayerControlsFocus.PLAY) {
        hidden = false
        focusTarget = focus
        revision += 1
    }

    fun hide() {
        hidden = true
        scrubTargetSeconds = null
    }

    fun recordActivity() {
        activityRevision += 1
    }

    fun toggle(status: PlaybackStatus) {
        if (visible(status)) hide() else show()
    }

    fun scrub(
        direction: Int,
        repeatCount: Int,
        positionSeconds: Double,
        durationSeconds: Double,
    ) {
        scrubTargetSeconds =
            scrubTargetSeconds(
                pendingSeconds = scrubTargetSeconds,
                positionSeconds = positionSeconds,
                durationSeconds = durationSeconds,
                direction = direction,
                repeatCount = repeatCount,
            )
        show(if (hidden) PlayerControlsFocus.TIMELINE else focusTarget)
    }

    fun takeScrubTarget(): Double? {
        val target = scrubTargetSeconds
        scrubTargetSeconds = null
        return target
    }
}
