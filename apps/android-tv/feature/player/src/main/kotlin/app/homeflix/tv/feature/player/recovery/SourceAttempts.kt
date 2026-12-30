package app.homeflix.tv.feature.player.recovery

private const val STUCK_PLAYBACK_REASON = "ERROR_CODE_TIMEOUT"
private const val STUCK_PLAYBACK_ERROR_TYPE = "playback"
private val STALL_REASONS =
    setOf(PlaybackHealthFailure.STARTUP_TIMEOUT, PlaybackHealthFailure.REBUFFER_TIMEOUT).map { it.name.lowercase() }

internal class SourceAttempts {
    val rejected = mutableSetOf<String>()
    private val stalled = mutableListOf<String>()
    private val offeredAgain = mutableSetOf<String>()
    private var stuckSourceId: String? = null

    fun retryStuck(
        sourceId: String,
        error: PlayerErrorDetails,
    ): Boolean {
        val stuck = error.reason == STUCK_PLAYBACK_REASON && error.telemetry["errorType"] == STUCK_PLAYBACK_ERROR_TYPE
        val retry = stuck && stuckSourceId != sourceId
        if (retry) stuckSourceId = sourceId
        return retry
    }

    fun reject(
        sourceId: String,
        error: PlayerErrorDetails,
    ) {
        rejected += sourceId
        if (error.reason in STALL_REASONS && offeredAgain.add(sourceId)) stalled += sourceId
    }

    fun nextStalled(): String? = stalled.removeFirstOrNull()?.also { rejected -= it }
}
