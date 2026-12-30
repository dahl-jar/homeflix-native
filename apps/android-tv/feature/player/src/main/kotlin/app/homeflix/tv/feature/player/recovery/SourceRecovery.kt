package app.homeflix.tv.feature.player.recovery

import app.homeflix.tv.feature.player.TrackOverride
import app.homeflix.tv.feature.player.controls.PlaybackStatus
import app.homeflix.tv.feature.player.session.AcceptedPlayback
import app.homeflix.tv.feature.player.session.NegotiationRequest
import app.homeflix.tv.feature.player.session.NoCompatibleSourceException
import app.homeflix.tv.feature.player.session.PLAYBACK_UNAVAILABLE_MESSAGE
import app.homeflix.tv.feature.player.session.PipelineEvent
import app.homeflix.tv.feature.player.session.PlaybackRuntime
import app.homeflix.tv.feature.player.session.PlayerBinding
import app.homeflix.tv.feature.player.session.RejectedPlaybackSourceException
import app.homeflix.tv.feature.player.session.advancePipeline
import app.homeflix.tv.feature.player.session.loadAccepted
import app.homeflix.tv.feature.player.session.logSource
import app.homeflix.tv.feature.player.session.logTerminalFailure
import app.homeflix.tv.feature.player.session.negotiateAtSeek
import app.homeflix.tv.feature.player.session.sessionSnapshot
import app.homeflix.tv.feature.player.tracks.restoreTracks
import kotlinx.coroutines.CancellationException

private const val SOURCE_FAILED_MESSAGE = "failed"
private const val DELIVERY_REJECTED_REASON = "delivery_rejected"
private const val RETRY_SAME_SOURCE_ACTION = "retry_same_source"
private const val NEXT_SOURCE_ACTION = "next_source"
private const val RESTORE_TRACKS_ACTION = "restore_tracks"

internal suspend fun PlaybackRuntime.negotiateNext(
    resumeTicks: Long,
    trackOverride: TrackOverride?,
    preferredSourceId: String? = null,
): AcceptedPlayback {
    val next =
        dependencies.negotiate(
            NegotiationRequest(
                item = request.item,
                userId = request.userId,
                startTimeTicks = resumeTicks,
                excludedSourceIds = attempts.rejected.toSet(),
                preferredMediaSourceId = preferredSourceId ?: request.preferredMediaSourceId,
                trackOverride = trackOverride,
                pipeline = dependencies.pipeline,
            ),
            ::advancePipeline,
        )
    if (next.released.mediaSourceId in attempts.rejected) throw NoCompatibleSourceException()
    logSource(next)
    return next
}

internal suspend fun PlaybackRuntime.negotiateAvailableSource(
    resumeTicks: Long,
    preferredSourceId: String? = null,
): AcceptedPlayback {
    var preferred = preferredSourceId
    while (true) {
        try {
            return negotiateNext(resumeTicks, trackOverride = null, preferredSourceId = preferred)
        } catch (failure: CancellationException) {
            throw failure
        } catch (expected: Exception) {
            if (closed || !skipRejected(expected)) preferred = stalledAfter(expected) ?: throw expected
        }
    }
}

private fun PlaybackRuntime.stalledAfter(failure: Exception): String? =
    if (!closed && failure is NoCompatibleSourceException) attempts.nextStalled() else null

private fun PlaybackRuntime.skipRejected(failure: Exception): Boolean {
    val rejection = failure as? RejectedPlaybackSourceException
    val skipped = rejection != null && attempts.rejected.add(rejection.mediaSourceId)
    if (skipped) {
        telemetry.log(
            "source_release_rejected",
            mapOf(
                "httpStatus" to rejection.httpStatus,
                "failureReason" to DELIVERY_REJECTED_REASON,
            ),
        )
        advancePipeline(PipelineEvent.Retry)
        update { it.copy(status = PlaybackStatus.LOADING, reason = null) }
    }
    return skipped
}

internal suspend fun PlaybackRuntime.recover(error: PlayerErrorDetails) {
    if (closed) return
    pendingRecoveryError = error
    if (recovering) return
    recovering = true
    requestedSeek = positionTracker?.pendingTarget
    try {
        var canContinue = true
        while (!closed && pendingRecoveryError != null && canContinue) {
            val currentError = checkNotNull(pendingRecoveryError)
            pendingRecoveryError = null
            canContinue = recoverNextSource(currentError)
        }
    } finally {
        requestedSeek = null
        recovering = false
        val pending = pendingRecoveryError
        if (!closed && pending != null) fireAndForget { recover(pending) }
    }
}

private suspend fun PlaybackRuntime.recoverNextSource(error: PlayerErrorDetails): Boolean {
    val (current, failedBinding) = activePlayback() ?: return false
    val sourceId = current.released.mediaSourceId
    val previous = fallbackTracks
    fallbackTracks = null
    val retrySameSource = previous == null && attempts.retryStuck(sourceId, error)
    val action =
        when {
            previous != null -> RESTORE_TRACKS_ACTION
            retrySameSource -> RETRY_SAME_SOURCE_ACTION
            else -> NEXT_SOURCE_ACTION
        }
    telemetry.log(
        "player_failed",
        error.telemetry.ifEmpty { mapOf("errorMessage" to error.reason) } +
            ("recoveryAction" to action),
    )
    advancePipeline(PipelineEvent.Failed(SOURCE_FAILED_MESSAGE))
    update { it.copy(status = PlaybackStatus.RECOVERING, reason = SOURCE_FAILED_MESSAGE) }
    val finalPosition = sessionSnapshot(failedBinding, failed = true)
    callbacks = null
    binding = null
    failedBinding.dispose()
    val stopping = reporter
    stops.send { stopping?.stop(finalPosition) }.join()
    val restored = previous?.takeUnless { closed }?.let { restoreTracks(it, finalPosition.positionTicks) } ?: false
    if (!restored && !retrySameSource) attempts.reject(sourceId, error)
    return restored ||
        (!closed && replaceSource(finalPosition.positionTicks, sourceId.takeIf { retrySameSource }))
}

private suspend fun PlaybackRuntime.replaceSource(
    resumeTicks: Long,
    preferred: String?,
): Boolean {
    advancePipeline(PipelineEvent.Retry)
    val next =
        try {
            negotiateAtSeek(resumeTicks) { negotiateAvailableSource(it, preferredSourceId = preferred) }
        } catch (failure: CancellationException) {
            throw failure
        } catch (expected: Exception) {
            failPlayback("no_compatible_source", expected)
            null
        }
    val canLoad = next != null && !closed
    return canLoad && loadRecoveredSource(checkNotNull(next))
}

private suspend fun PlaybackRuntime.loadRecoveredSource(next: AcceptedPlayback): Boolean =
    try {
        loadAccepted(next, requestedSeek, paused = !state.value.playWhenReady)
        true
    } catch (failure: CancellationException) {
        throw failure
    } catch (expected: Exception) {
        failPlayback("source_load_failed", expected)
        false
    }

internal fun PlaybackRuntime.failPlayback(
    reason: String,
    failure: Exception,
) {
    if (closed) return
    advancePipeline(PipelineEvent.Failed(PLAYBACK_UNAVAILABLE_MESSAGE))
    update { it.copy(status = PlaybackStatus.FAILED, reason = PLAYBACK_UNAVAILABLE_MESSAGE) }
    logTerminalFailure(reason, failure)
}

private fun PlaybackRuntime.activePlayback(): Pair<AcceptedPlayback, PlayerBinding>? {
    val current = accepted
    val activeBinding = binding
    return if (current != null && activeBinding != null) current to activeBinding else null
}
