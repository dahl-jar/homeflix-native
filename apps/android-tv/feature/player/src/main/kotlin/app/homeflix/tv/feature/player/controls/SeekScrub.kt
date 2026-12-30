package app.homeflix.tv.feature.player.controls

const val SCRUB_STEP_SECONDS = 10.0
const val SCRUB_COMMIT_DELAY_MS = 400L
const val NEAR_END_SECONDS = 15.0
private const val FAST_STEP_SECONDS = 30.0
private const val FASTEST_STEP_SECONDS = 60.0
private const val FAST_REPEAT_COUNT = 6
private const val FASTEST_REPEAT_COUNT = 16

fun scrubStepSeconds(repeatCount: Int): Double =
    when {
        repeatCount >= FASTEST_REPEAT_COUNT -> FASTEST_STEP_SECONDS
        repeatCount >= FAST_REPEAT_COUNT -> FAST_STEP_SECONDS
        else -> SCRUB_STEP_SECONDS
    }

fun scrubTargetSeconds(
    pendingSeconds: Double?,
    positionSeconds: Double,
    durationSeconds: Double,
    direction: Int,
    repeatCount: Int,
): Double {
    val target = (pendingSeconds ?: positionSeconds) + direction * scrubStepSeconds(repeatCount)
    return if (durationSeconds > 0) target.coerceIn(0.0, durationSeconds) else target.coerceAtLeast(0.0)
}

fun isNearEnd(
    positionSeconds: Double,
    durationSeconds: Double,
): Boolean = durationSeconds > 0 && durationSeconds - positionSeconds <= NEAR_END_SECONDS
