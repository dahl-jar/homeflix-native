package app.homeflix.tv.feature.player.recovery

private const val DEFAULT_BACKWARD_TOLERANCE_SECONDS = 5.0

data class PositionDecision(
    val accepted: Boolean,
    val positionSeconds: Double,
)

class PlaybackPositionTracker(
    startPositionSeconds: Double,
    private val backwardToleranceSeconds: Double = DEFAULT_BACKWARD_TOLERANCE_SECONDS,
) {
    var confirmedPositionSeconds: Double = startPositionSeconds.coerceAtLeast(0.0)
        private set

    var pendingTarget: Double? = null
        private set

    fun armUserSeek(positionSeconds: Double) {
        pendingTarget = positionSeconds.coerceAtLeast(0.0)
    }

    fun confirmSeek(positionSeconds: Double) {
        if (pendingTarget == null) return
        pendingTarget = null
        confirmedPositionSeconds = positionSeconds.coerceAtLeast(0.0)
    }

    fun snapshot(observed: Double): Double =
        if (pendingTarget != null || observed < confirmedPositionSeconds - backwardToleranceSeconds) {
            confirmedPositionSeconds
        } else {
            observed.coerceAtLeast(0.0)
        }

    fun update(observedPositionSeconds: Double): PositionDecision {
        val observed = observedPositionSeconds.coerceAtLeast(0.0)
        val target = pendingTarget
        val stale = target != null && kotlin.math.abs(observed - target) > backwardToleranceSeconds
        val backward = target == null && observed < confirmedPositionSeconds - backwardToleranceSeconds
        if (stale || backward) return PositionDecision(accepted = stale, positionSeconds = confirmedPositionSeconds)
        pendingTarget = null
        confirmedPositionSeconds = observed
        return PositionDecision(accepted = true, positionSeconds = observed)
    }
}
