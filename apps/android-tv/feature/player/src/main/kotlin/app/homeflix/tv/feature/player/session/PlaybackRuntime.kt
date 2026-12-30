package app.homeflix.tv.feature.player.session

import androidx.media3.common.text.Cue
import app.homeflix.tv.feature.player.NATIVE_AUDIO_UNAVAILABLE_REASON
import app.homeflix.tv.feature.player.TrackOverride
import app.homeflix.tv.feature.player.controls.PlaybackStatus
import app.homeflix.tv.feature.player.recovery.PlaybackEngineState
import app.homeflix.tv.feature.player.recovery.PlaybackHealthFailure
import app.homeflix.tv.feature.player.recovery.PlaybackHealthMonitor
import app.homeflix.tv.feature.player.recovery.PlaybackPositionTracker
import app.homeflix.tv.feature.player.recovery.PlayerErrorDetails
import app.homeflix.tv.feature.player.recovery.PositionDecision
import app.homeflix.tv.feature.player.recovery.SourceAttempts
import app.homeflix.tv.feature.player.recovery.failPlayback
import app.homeflix.tv.feature.player.recovery.negotiateAvailableSource
import app.homeflix.tv.feature.player.recovery.recover
import app.homeflix.tv.feature.player.tracks.changeAudio
import app.homeflix.tv.feature.player.tracks.changeSubtitle
import app.homeflix.tv.feature.player.tracks.restoreAudio
import app.homeflix.tv.feature.player.tracks.selectEqualAudio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val WAITING_STOPS_TIMEOUT_MS = 1_000L

@Suppress("TooManyFunctions")
class PlaybackRuntime(
    internal val scope: CoroutineScope,
    internal val dependencies: PlaybackRuntimeDependencies,
    internal val request: PlaybackStartRequest,
) {
    internal val telemetry = dependencies.telemetry

    internal val state = MutableStateFlow(PlaybackSnapshot())
    val snapshot: StateFlow<PlaybackSnapshot> = state.asStateFlow()

    internal var accepted: AcceptedPlayback? = null
    internal var reporter: PlaybackSessionReporter? = null
    internal var callbacks: Callbacks? = null
    internal var binding: PlayerBinding? = null
    private val shutdown = CompletableDeferred<Unit>()
    internal var closed = false
    internal var previousAudio: PlaybackTrack? = null
    internal var requestedSeek: Double? = null
    internal var recovering = false
    internal var pendingRecoveryError: PlayerErrorDetails? = null
    internal var suppressPipelineEvents = false
    internal var started = false
    internal var firstFrameRendered = false
    internal var subtitleCueReported = false
    internal var positionTracker: PlaybackPositionTracker? = null
    internal var healthMonitor: PlaybackHealthMonitor? = null
    internal var memoryMonitorJob: Job? = null
    internal var engineState = PlaybackEngineState.IDLE
    internal var bufferingStartedAtMs: Long? = null
    internal val attempts = SourceAttempts()
    internal val triedAudio = mutableSetOf<Int>()
    internal var fallbackTracks: TrackOverride? = null
    internal val stops = SessionStops(scope)

    suspend fun start() {
        if (closed) return
        update { it.copy(status = PlaybackStatus.LOADING, reason = null) }
        try {
            val source = negotiateAvailableSource(request.startTimeTicks)
            loadAccepted(source)
            if (!closed) startMemoryMonitoring()
        } catch (failure: CancellationException) {
            throw failure
        } catch (expected: Exception) {
            failPlayback("startup_failed", expected)
        }
    }

    fun play() {
        binding?.play()
        update { it.copy(playWhenReady = true) }
    }

    fun pause() {
        binding?.pause()
        update { it.copy(playWhenReady = false) }
    }

    fun togglePlayback() {
        if (state.value.playWhenReady) pause() else play()
    }

    fun seekTo(seconds: Double) = seekPosition(seconds)

    suspend fun selectAudioTrack(track: PlaybackTrack) = changeAudio(track)

    suspend fun selectSubtitleTrack(track: PlaybackTrack?) = changeSubtitle(track)

    suspend fun stop(status: PlaybackStatus = PlaybackStatus.ENDED) {
        if (closed) return shutdown.await()
        closed = true
        withContext(NonCancellable) {
            try {
                finishStops()
                reportStopped(failed = status == PlaybackStatus.FAILED)
                telemetry.log(
                    "pipeline_stopped",
                    mapOf(
                        "videoCurrentTime" to state.value.positionSeconds,
                        "videoEnded" to (status == PlaybackStatus.ENDED),
                    ),
                )
            } finally {
                memoryMonitorJob?.cancel()
                memoryMonitorJob = null
                val active = binding
                binding = null
                try {
                    active?.dispose()
                } finally {
                    update { it.copy(status = status) }
                    shutdown.complete(Unit)
                }
            }
        }
    }

    private suspend fun finishStops() {
        if (binding == null) return stops.pending().joinAll()
        withTimeoutOrNull(WAITING_STOPS_TIMEOUT_MS) { stops.pending().joinAll() }
        stops.cancel()
    }

    fun dismissNotice() {
        update { it.copy(notice = null) }
    }

    internal fun update(change: (PlaybackSnapshot) -> PlaybackSnapshot) {
        state.value = change(state.value)
    }

    internal fun fireAndForget(block: suspend () -> Unit) {
        scope.launch { block() }
    }

    internal inner class Callbacks : PlayerCallbacks {
        override fun onReady(durationSeconds: Double) {
            if (callbacks !== this || closed) return
            update { it.copy(status = statusAfterReady(), durationSeconds = durationSeconds) }
            if (!state.value.playWhenReady) advancePipeline(PipelineEvent.Playing)
            telemetry.log("source_ready", mapOf("videoDuration" to durationSeconds))
        }

        override fun onPlayingChange(isPlaying: Boolean) {
            if (callbacks !== this || closed || binding == null) return
            if (isPlaying) {
                startPlaybackOnce()
                if (started) update { it.copy(status = PlaybackStatus.PLAYING) }
            }
        }

        override fun onTimeUpdate(
            positionSeconds: Double,
            durationSeconds: Double,
            bufferedSeconds: Double,
            playbackAdvanced: Boolean,
        ) {
            if (callbacks !== this || closed) return
            val decision = positionTracker?.update(positionSeconds) ?: PositionDecision(true, positionSeconds)
            if (!decision.accepted) {
                handleRejectedPosition(decision)
            } else {
                handleAcceptedPosition(decision, durationSeconds, bufferedSeconds, playbackAdvanced)
            }
        }

        private fun handleRejectedPosition(decision: PositionDecision) {
            update { it.copy(positionSeconds = decision.positionSeconds) }
            if (started || firstFrameRendered) recoverFromHealthFailure(PlaybackHealthFailure.BACKWARD_JUMP)
        }

        private fun handleAcceptedPosition(
            decision: PositionDecision,
            durationSeconds: Double,
            bufferedSeconds: Double,
            playbackAdvanced: Boolean,
        ) {
            update {
                it.copy(
                    positionSeconds = decision.positionSeconds,
                    durationSeconds = durationSeconds,
                    bufferedSeconds = bufferedSeconds,
                )
            }
            healthMonitor?.onPosition(decision.positionSeconds, dependencies.monitoring.nowMs())
            healthMonitor?.evaluate(dependencies.monitoring.nowMs())?.let(::recoverFromHealthFailure)
            if (playbackAdvanced) startPlaybackOnce()
            val activeBinding = binding
            if (activeBinding != null) {
                reporter?.let { activeReporter ->
                    val current = sessionSnapshot(activeBinding)
                    fireAndForget { activeReporter.progress(current) }
                }
            }
        }

        override fun onEnded() {
            if (callbacks !== this || closed) return
            val expectedDurationSeconds =
                request.item.runTimeTicks
                    ?.toDouble()
                    ?.div(SESSION_TICKS_PER_SECOND)
                    ?: state.value.durationSeconds
            val positionSeconds = positionTracker?.confirmedPositionSeconds ?: state.value.positionSeconds
            val failure = healthMonitor?.onEnded(positionSeconds, expectedDurationSeconds)
            if (failure == null) {
                fireAndForget { if (callbacks === this) stop(PlaybackStatus.ENDED) }
            } else {
                recoverFromHealthFailure(failure)
            }
        }

        override fun onError(error: PlayerErrorDetails) {
            if (callbacks !== this || closed) return
            val audioFailed = error.reason == NATIVE_AUDIO_UNAVAILABLE_REASON
            if (audioFailed && previousAudio != null) {
                restoreAudio()
            } else if (!audioFailed || !selectEqualAudio()) {
                fireAndForget { if (callbacks === this) recover(error) }
            }
        }

        override fun onPlaybackStateChange(
            state: PlaybackEngineState,
            playWhenReady: Boolean,
        ) {
            if (callbacks !== this || closed || binding == null) return
            val wasPlayingRequested = this@PlaybackRuntime.state.value.playWhenReady
            update {
                it.copy(
                    playWhenReady = playWhenReady,
                    status = if (started && !playWhenReady) PlaybackStatus.PAUSED else it.status,
                )
            }
            if (started && wasPlayingRequested && !playWhenReady) {
                val current = sessionSnapshot(checkNotNull(binding))
                telemetry.log(
                    "playback_paused",
                    mapOf(
                        "videoCurrentTime" to this@PlaybackRuntime.state.value.positionSeconds,
                    ),
                )
                reporter?.let { activeReporter ->
                    fireAndForget { activeReporter.progress(current, force = true) }
                }
            }
            engineState = state
            trackBuffering(state, playWhenReady)
            healthMonitor?.onState(state, playWhenReady, dependencies.monitoring.nowMs())
            healthMonitor?.evaluate(dependencies.monitoring.nowMs())?.let(::recoverFromHealthFailure)
        }

        override fun onSeek(positionSeconds: Double) {
            if (callbacks !== this || closed) return
            positionTracker?.confirmSeek(positionSeconds)
        }

        override fun onFirstFrame() {
            if (callbacks !== this || closed) return
            firstFrameRendered = true
            healthMonitor?.onFirstFrame(dependencies.monitoring.nowMs())
            telemetry.log("first_frame_rendered")
        }

        override fun onSubtitleCues(cues: List<Cue>) {
            if (callbacks !== this || closed) return
            update { it.copy(subtitleCues = cues) }
            if (cues.isNotEmpty() && !subtitleCueReported) {
                subtitleCueReported = true
                telemetry.log(
                    "subtitle_cues_observed",
                    mapOf(
                        "subtitleCueCount" to cues.size,
                        "videoCurrentTime" to state.value.positionSeconds,
                    ),
                )
            }
        }

        override fun onFormatSelected(
            trackType: String,
            fields: Map<String, Any?>,
        ) {
            if (callbacks !== this || closed) return
            telemetry.log("${trackType}_format_selected", fields)
        }

        override fun onPlaybackQuality(summary: String) {
            if (callbacks !== this || closed) return
            val current = state.value
            telemetry.log(
                "playback_quality_sample",
                mapOf(
                    "reasoning" to summary,
                    "videoCurrentTime" to current.positionSeconds,
                    "bufferedEnd" to current.bufferedSeconds,
                    "videoPaused" to !current.playWhenReady,
                ),
            )
        }

        override fun onDecoderInitialized(
            trackType: String,
            decoderName: String,
        ) {
            if (callbacks !== this || closed) return
            telemetry.log("${trackType}_decoder_initialized", mapOf("decoderName" to decoderName))
        }

        private fun recoverFromHealthFailure(failure: PlaybackHealthFailure) {
            val reason = failure.name.lowercase()
            fireAndForget {
                if (callbacks !== this) return@fireAndForget
                recover(
                    PlayerErrorDetails(
                        reason = reason,
                        telemetry = mapOf("failureType" to reason),
                    ),
                )
            }
        }

        private fun statusAfterReady(): PlaybackStatus =
            when {
                started -> state.value.status
                state.value.playWhenReady -> PlaybackStatus.READY
                else -> PlaybackStatus.PAUSED
            }
    }
}
