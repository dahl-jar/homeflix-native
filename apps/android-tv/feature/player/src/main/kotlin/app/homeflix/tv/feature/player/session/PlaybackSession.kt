package app.homeflix.tv.feature.player.session

import app.homeflix.tv.feature.player.SessionContext
import app.homeflix.tv.feature.player.SessionSnapshot
import app.homeflix.tv.feature.player.TrackOverride
import app.homeflix.tv.feature.player.controls.PlaybackStatus
import app.homeflix.tv.feature.player.recovery.PlaybackEngineState
import app.homeflix.tv.feature.player.recovery.PlaybackHealthMonitor
import app.homeflix.tv.feature.player.recovery.PlaybackPositionTracker
import app.homeflix.tv.feature.player.tracks.overrideTracks
import app.homeflix.tv.feature.player.tracks.selectedAudioIndex
import app.homeflix.tv.feature.player.tracks.selectedSubtitleIndex

internal const val SESSION_TICKS_PER_SECOND = 10_000_000L
internal const val PLAYBACK_UNAVAILABLE_MESSAGE = "Playback could not be prepared"
private const val PLAYER_STAGE_ID = "player"
private const val PLAYER_STAGE_LABEL = "Starting player"
private const val PLAYER_STAGE_ORDER = 1_000

internal suspend fun PlaybackRuntime.loadAccepted(
    next: AcceptedPlayback,
    resumeSeconds: Double? = null,
    paused: Boolean = false,
) {
    if (closed) return
    val nextBinding = dependencies.bindPlayer(Callbacks().also { callbacks = it })
    binding = nextBinding
    var installed = false
    try {
        install(next, nextBinding)
        if (closed) return
        if (resumeSeconds != null) {
            positionTracker?.armUserSeek(resumeSeconds)
            nextBinding.seekTo(resumeSeconds)
        }
        if (paused) nextBinding.pause()
        installed = true
    } finally {
        if (!installed && binding === nextBinding) {
            callbacks = null
            binding = null
            reporter = null
            accepted = null
            pendingRecoveryError = null
            nextBinding.dispose()
        }
    }
}

private suspend fun PlaybackRuntime.install(
    next: AcceptedPlayback,
    nextBinding: PlayerBinding,
) {
    previousAudio = null
    fallbackTracks = null
    triedAudio.clear()
    accepted = next
    started = false
    firstFrameRendered = false
    subtitleCueReported = false
    positionTracker = PlaybackPositionTracker(next.startSeconds)
    healthMonitor = PlaybackHealthMonitor().also { it.onLoad(dependencies.monitoring.nowMs()) }
    engineState = PlaybackEngineState.IDLE
    bufferingStartedAtMs = null
    reporter = dependencies.createReporter(sessionContext(next))
    val tracks =
        trackCatalog(
            mediaSource = next.mediaSource,
            audioStreamIndex = next.released.audioStreamIndex,
            subtitleStreamIndex = next.released.subtitleStreamIndex,
        )
    update {
        it.copy(
            status = PlaybackStatus.LOADING,
            reason = null,
            positionSeconds = next.startSeconds,
            bufferedSeconds = next.startSeconds,
            subtitleCues = emptyList(),
            tracks = tracks,
        )
    }
    advancePipeline(
        PipelineEvent.StageProgress(
            stageId = PLAYER_STAGE_ID,
            label = PLAYER_STAGE_LABEL,
            order = PLAYER_STAGE_ORDER,
            status = StageStatus.ACTIVE,
        ),
    )
    nextBinding.selectNativeSubtitleTrack(tracks.selectedSubtitleTrack?.typeOrdinal)
    nativeAudioOrdinal(next.videoSource, tracks)?.let(nextBinding::selectNativeAudioTrack)
    nextBinding.load(next.videoSource, next.startSeconds)
}

private fun PlaybackRuntime.nativeAudioOrdinal(
    videoSource: PlayerMediaSource,
    tracks: TrackCatalog,
): Int? {
    val selected = tracks.selectedAudioTrack ?: return null
    val fullFile = videoSource.timelineMode == TimelineMode.ABSOLUTE_ITEM && !videoSource.hls
    return if (fullFile) selected.typeOrdinal else 0
}

internal suspend fun PlaybackRuntime.reportStopped(failed: Boolean) {
    val activeBinding = binding ?: return
    reporter?.stop(sessionSnapshot(activeBinding, failed = failed))
}

private fun PlaybackRuntime.sessionContext(next: AcceptedPlayback): SessionContext =
    SessionContext(
        itemId = request.item.id,
        mediaSourceId = next.released.mediaSourceId,
        playSessionId = next.released.playSessionId,
        pipelineId = next.released.pipelineId,
        attemptId = next.released.attemptId,
        playMethod = next.released.playMethod,
    )

internal fun PlaybackRuntime.sessionSnapshot(
    activeBinding: PlayerBinding,
    failed: Boolean = false,
): SessionSnapshot {
    val player = activeBinding.snapshot()
    val positionSeconds = confirmedPositionSeconds(player.positionSeconds)
    return SessionSnapshot(
        positionTicks = (positionSeconds * SESSION_TICKS_PER_SECOND).toLong(),
        isPaused = player.isPaused,
        audioStreamIndex = selectedAudioIndex,
        subtitleStreamIndex = selectedSubtitleIndex,
        failed = failed,
    )
}

internal fun PlaybackRuntime.positionTicks(activeBinding: PlayerBinding): Long =
    (confirmedPositionSeconds(activeBinding.snapshot().positionSeconds) * SESSION_TICKS_PER_SECOND).toLong()

private fun PlaybackRuntime.confirmedPositionSeconds(observedPositionSeconds: Double): Double =
    positionTracker?.snapshot(observedPositionSeconds) ?: observedPositionSeconds

internal fun PlaybackRuntime.startPlaybackOnce() {
    if (started || closed) return
    val activeBinding = binding ?: return
    started = true
    fallbackTracks = null
    update { it.copy(status = PlaybackStatus.PLAYING) }
    advancePipeline(PipelineEvent.Playing)
    reporter?.let { activeReporter ->
        val current = sessionSnapshot(activeBinding)
        telemetry.log("playback_started", mapOf("videoCurrentTime" to state.value.positionSeconds))
        val stopping = previousStop
        fireAndForget {
            stopping?.join()
            activeReporter.start(current)
        }
    }
}

internal fun PlaybackRuntime.seekPosition(seconds: Double) {
    val current = accepted ?: return
    requestedSeek = seconds
    if (current.videoSource.timeline(current.startSeconds).requiresNewStream(seconds)) {
        val tracks = TrackOverride(current.released.mediaSourceId, selectedAudioIndex, selectedSubtitleIndex)
        if (!recovering) fireAndForget { overrideTracks(tracks, seekSeconds = requestedSeek) }
    } else {
        positionTracker?.armUserSeek(seconds)
        binding?.seekTo(seconds)
    }
}
