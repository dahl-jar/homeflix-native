package app.homeflix.tv.feature.player.session

import app.homeflix.tv.feature.player.recovery.PlaybackEngineState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal fun PlaybackRuntime.advancePipeline(event: PipelineEvent) {
    if (closed || suppressPipelineEvents) return
    update { it.copy(pipeline = it.pipeline.transition(event)) }
    if (event is PipelineEvent.StageProgress && event.status == StageStatus.FAILED) {
        val progress = state.value.pipeline
        val failureReason = checkNotNull(progress.reason)
        val reason = progress.sourceAttempt?.let { "Source $it: $failureReason" } ?: failureReason
        telemetry.log(
            "source_failed",
            mapOf(
                "sourceCount" to progress.sourceCount,
                "stage" to event.stageId,
                "reason" to reason,
                "failureReason" to failureReason,
            ),
        )
    }
}

internal fun PlaybackRuntime.logSource(next: AcceptedPlayback) {
    telemetry.log("sources_loaded", mapOf("sourceCount" to next.sourceCount))
    telemetry.log(
        "source_selected",
        mapOf(
            "playMethod" to next.released.playMethod.wireName,
            "isRemote" to next.mediaSource.isRemote,
            "container" to next.mediaSource.container,
        ),
    )
    telemetry.log(
        "tracks_resolved",
        mapOf(
            "audioStreamIndex" to next.released.audioStreamIndex,
            "subtitleStreamIndex" to next.released.subtitleStreamIndex,
            "audioTrackCount" to next.mediaSource.mediaStreams.count { it.type == "Audio" },
            "subtitleTrackCount" to next.mediaSource.mediaStreams.count { it.type == "Subtitle" },
        ),
    )
    telemetry.log(
        "source_accepted",
        mapOf(
            "videoDelivery" to next.videoDelivery,
            "audioDelivery" to next.audioDelivery,
            "sourceWidth" to next.sourceWidth,
            "sourceHeight" to next.sourceHeight,
        ),
    )
}

internal fun PlaybackRuntime.logTerminalFailure(
    reason: String,
    failure: Exception,
) {
    telemetry.log(
        "playback_failed",
        mapOf(
            "reason" to reason,
            "errorType" to failure.javaClass.simpleName,
            "errorMessage" to (failure as? NoCompatibleSourceException)?.message,
        ),
    )
}

internal fun PlaybackRuntime.startMemoryMonitoring() {
    val memoryUsage = dependencies.monitoring.memoryUsage ?: return
    if (memoryMonitorJob != null) return
    memoryMonitorJob =
        scope.launch {
            while (isActive && !closed) {
                delay(PLAYBACK_MEMORY_SAMPLE_INTERVAL_MS)
                if (!closed) {
                    val current = state.value
                    telemetry.log(
                        "memory_snapshot",
                        playbackMemoryTelemetry(
                            usage = memoryUsage(),
                            playbackStatus = current.status,
                            engineState = engineState,
                            positionSeconds = current.positionSeconds,
                            bufferedSeconds = current.bufferedSeconds,
                        ),
                    )
                }
            }
        }
}

internal fun PlaybackRuntime.trackBuffering(
    state: PlaybackEngineState,
    playWhenReady: Boolean,
) {
    val nowMs = dependencies.monitoring.nowMs()
    when {
        state == PlaybackEngineState.BUFFERING && playWhenReady && bufferingStartedAtMs == null -> {
            bufferingStartedAtMs = nowMs
            val positionSeconds = this.state.value.positionSeconds
            telemetry.log("buffering_started", mapOf("videoCurrentTime" to positionSeconds))
        }
        state == PlaybackEngineState.READY && bufferingStartedAtMs != null -> {
            val startedAtMs = checkNotNull(bufferingStartedAtMs)
            bufferingStartedAtMs = null
            telemetry.log(
                "buffering_recovered",
                mapOf(
                    "videoCurrentTime" to this.state.value.positionSeconds,
                    "bufferingDurationMs" to (nowMs - startedAtMs).coerceAtLeast(0),
                ),
            )
        }
        !playWhenReady -> bufferingStartedAtMs = null
    }
}
