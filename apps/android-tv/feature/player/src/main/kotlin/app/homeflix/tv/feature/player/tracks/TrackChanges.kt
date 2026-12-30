package app.homeflix.tv.feature.player.tracks

import app.homeflix.tv.core.network.ApiException
import app.homeflix.tv.feature.player.PlayMethod
import app.homeflix.tv.feature.player.TrackOverride
import app.homeflix.tv.feature.player.recovery.failPlayback
import app.homeflix.tv.feature.player.recovery.negotiateNext
import app.homeflix.tv.feature.player.recovery.recover
import app.homeflix.tv.feature.player.session.AcceptedPlayback
import app.homeflix.tv.feature.player.session.PLAYBACK_UNAVAILABLE_MESSAGE
import app.homeflix.tv.feature.player.session.PlaybackNotice
import app.homeflix.tv.feature.player.session.PlaybackRuntime
import app.homeflix.tv.feature.player.session.PlaybackTrack
import app.homeflix.tv.feature.player.session.PlayerBinding
import app.homeflix.tv.feature.player.session.SESSION_TICKS_PER_SECOND
import app.homeflix.tv.feature.player.session.TimelineMode
import app.homeflix.tv.feature.player.session.loadAccepted
import app.homeflix.tv.feature.player.session.logTerminalFailure
import app.homeflix.tv.feature.player.session.positionTicks
import app.homeflix.tv.feature.player.session.seekPosition
import app.homeflix.tv.feature.player.session.sessionSnapshot
import app.homeflix.tv.feature.player.session.timeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val NO_SUBTITLE_STREAM_INDEX = -1

internal suspend fun PlaybackRuntime.changeAudio(track: PlaybackTrack) {
    val current = accepted ?: return
    if (binding == null || track.streamIndex == selectedAudioIndex) return
    if (current.released.playMethod == PlayMethod.DIRECT_PLAY) {
        val active = checkNotNull(binding)
        previousAudio = state.value.tracks.selectedAudioTrack
        try {
            updateSelectedTracks(audioStreamIndex = track.streamIndex)
            active.selectNativeAudioTrack(track.typeOrdinal)
            telemetry.log(
                "track_override_requested",
                mapOf("audioStreamIndex" to track.streamIndex, "delivery" to "native"),
            )
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: RuntimeException) {
            restoreAudio()
        }
    } else {
        overrideTracks(
            TrackOverride(
                mediaSourceId = current.released.mediaSourceId,
                audioStreamIndex = track.streamIndex,
                subtitleStreamIndex = selectedSubtitleIndex,
            ),
        )
    }
}

internal suspend fun PlaybackRuntime.changeSubtitle(track: PlaybackTrack?) {
    val current = accepted ?: return
    val subtitleStreamIndex = track?.streamIndex ?: NO_SUBTITLE_STREAM_INDEX
    if (subtitleStreamIndex == selectedSubtitleIndex) return
    val nativeSwitch =
        current.videoSource.timelineMode == TimelineMode.ABSOLUTE_ITEM &&
            !current.videoSource.hls &&
            track?.isExternal != true
    if (nativeSwitch) {
        selectNativeSubtitle(track, subtitleStreamIndex)
    } else {
        overrideTracks(
            TrackOverride(
                mediaSourceId = current.released.mediaSourceId,
                audioStreamIndex = selectedAudioIndex,
                subtitleStreamIndex = subtitleStreamIndex,
            ),
            manualSubtitleChange = true,
        )
    }
}

private fun PlaybackRuntime.selectNativeSubtitle(
    track: PlaybackTrack?,
    subtitleStreamIndex: Int,
) {
    try {
        binding?.selectNativeSubtitleTrack(track?.typeOrdinal)
        update { it.copy(subtitleCues = emptyList()) }
        updateSelectedTracks(subtitleStreamIndex = subtitleStreamIndex)
        telemetry.log(
            "track_override_requested",
            mapOf("subtitleStreamIndex" to subtitleStreamIndex, "delivery" to "native"),
        )
    } catch (failure: CancellationException) {
        throw failure
    } catch (expected: RuntimeException) {
        handleTrackOverrideFailure(expected, manualSubtitleChange = true)
    }
}

internal suspend fun PlaybackRuntime.overrideTracks(
    trackOverride: TrackOverride,
    manualSubtitleChange: Boolean = false,
    seekSeconds: Double? = null,
) {
    if (closed || recovering) return
    val activeBinding = binding ?: return
    recovering = true
    suppressPipelineEvents = true
    try {
        telemetry.log(
            "track_override_requested",
            mapOf(
                "audioStreamIndex" to trackOverride.audioStreamIndex,
                "subtitleStreamIndex" to trackOverride.subtitleStreamIndex,
            ),
        )
        requestedSeek = seekSeconds ?: positionTracker?.pendingTarget
        replaceTracks(activeBinding, trackOverride, manualSubtitleChange, seeking = seekSeconds != null)
    } finally {
        requestedSeek = null
        suppressPipelineEvents = false
        recovering = false
        val pending = pendingRecoveryError
        if (!closed && pending != null) fireAndForget { recover(pending) }
    }
}

private suspend fun PlaybackRuntime.replaceTracks(
    activeBinding: PlayerBinding,
    trackOverride: TrackOverride,
    manualSubtitleChange: Boolean,
    seeking: Boolean,
) {
    val initialTicks = requestedSeek?.let { (it * SESSION_TICKS_PER_SECOND).toLong() }
    var resumeTicks = initialTicks ?: positionTicks(activeBinding)
    while (!closed) {
        val next = prepareTrackOverride(resumeTicks, trackOverride, manualSubtitleChange, seeking)
        if (next == null || closed) return
        val target = requestedSeek ?: positionTicks(activeBinding).toDouble() / SESSION_TICKS_PER_SECOND
        if (!next.videoSource.timeline(next.startSeconds).requiresNewStream(target)) {
            val previous =
                TrackOverride(trackOverride.mediaSourceId, selectedAudioIndex, selectedSubtitleIndex)
                    .takeIf { trackOverride.audioStreamIndex != selectedAudioIndex }
            commitTrackOverride(activeBinding, next, target, previous)
            return
        }
        resumeTicks = (target * SESSION_TICKS_PER_SECOND).toLong()
    }
}

private suspend fun PlaybackRuntime.prepareTrackOverride(
    resumeTicks: Long,
    trackOverride: TrackOverride,
    manualSubtitleChange: Boolean,
    seeking: Boolean,
): AcceptedPlayback? {
    val previousAttempt = dependencies.pipeline.currentAttempt
    return try {
        negotiateNext(resumeTicks, trackOverride)
    } catch (failure: CancellationException) {
        dependencies.pipeline.restoreAttempt(previousAttempt)
        throw failure
    } catch (expected: Exception) {
        dependencies.pipeline.restoreAttempt(previousAttempt)
        if (!closed) handleTrackOverrideFailure(expected, manualSubtitleChange, seeking)
        null
    }
}

private suspend fun PlaybackRuntime.commitTrackOverride(
    activeBinding: PlayerBinding,
    next: AcceptedPlayback,
    resumeSeconds: Double,
    previous: TrackOverride?,
) {
    val last = sessionSnapshot(activeBinding)
    val stopping = reporter
    previousStop = scope.launch { stopping?.stop(last) }
    callbacks = null
    activeBinding.dispose()
    pendingRecoveryError = null
    binding = null
    try {
        loadAccepted(next, resumeSeconds, last.isPaused)
        fallbackTracks = previous
    } catch (failure: CancellationException) {
        throw failure
    } catch (expected: Exception) {
        val resumeTicks = (resumeSeconds * SESSION_TICKS_PER_SECOND).toLong()
        if (previous == null || !restoreTracks(previous, resumeTicks)) {
            handleTrackOverrideFailure(expected, manualSubtitleChange = false)
        }
    }
}

private fun PlaybackRuntime.handleTrackOverrideFailure(
    failure: Exception,
    manualSubtitleChange: Boolean,
    seeking: Boolean = false,
) {
    val current = accepted
    if (!manualSubtitleChange && binding != null && current != null) {
        if (seeking) {
            seekPosition(current.startSeconds)
        } else {
            update { it.copy(notice = PlaybackNotice.AUDIO_SWITCH_FAILED) }
        }
        return
    }
    if (!manualSubtitleChange) {
        suppressPipelineEvents = false
        failPlayback(PLAYBACK_UNAVAILABLE_MESSAGE)
        logTerminalFailure("track_override_failed", failure)
        return
    }
    binding?.selectNativeSubtitleTrack(null)
    updateSelectedTracks(subtitleStreamIndex = NO_SUBTITLE_STREAM_INDEX)
    update { it.copy(subtitleCues = emptyList(), reason = null) }
    telemetry.log(
        "subtitle_switch_failed",
        mapOf(
            "reason" to "manual_subtitle_change_failed",
            "recoveryAction" to "subtitles_off",
            "subtitleStreamIndex" to NO_SUBTITLE_STREAM_INDEX,
            "errorType" to if (failure is ApiException) "http" else "subtitle_preparation",
            "httpStatus" to (failure as? ApiException)?.status,
        ),
    )
}

internal val PlaybackRuntime.selectedAudioIndex: Int
    get() =
        state.value.tracks.selectedAudioTrack
            ?.streamIndex
            ?: accepted?.released?.audioStreamIndex
            ?: NO_SUBTITLE_STREAM_INDEX

internal val PlaybackRuntime.selectedSubtitleIndex: Int
    get() =
        state.value.tracks.selectedSubtitleTrack
            ?.streamIndex
            ?: NO_SUBTITLE_STREAM_INDEX

internal fun PlaybackRuntime.updateSelectedTracks(
    audioStreamIndex: Int? = null,
    subtitleStreamIndex: Int? = null,
) {
    update { current ->
        val tracks = current.tracks
        current.copy(
            tracks =
                tracks.copy(
                    selectedAudioTrack =
                        audioStreamIndex
                            ?.let { index -> tracks.audioTracks.find { it.streamIndex == index } }
                            ?: tracks.selectedAudioTrack,
                    selectedSubtitleTrack =
                        if (subtitleStreamIndex != null) {
                            tracks.subtitleTracks.find { it.streamIndex == subtitleStreamIndex }
                        } else {
                            tracks.selectedSubtitleTrack
                        },
                ),
        )
    }
}
