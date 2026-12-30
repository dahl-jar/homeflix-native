package app.homeflix.tv.feature.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import app.homeflix.tv.feature.player.recovery.PlaybackEngineState
import app.homeflix.tv.feature.player.recovery.PlayerErrorDetails
import app.homeflix.tv.feature.player.recovery.playerErrorDetails
import app.homeflix.tv.feature.player.session.PlaybackQualityMonitor
import app.homeflix.tv.feature.player.session.PlaybackStartGate
import app.homeflix.tv.feature.player.session.PlaybackTimeline
import app.homeflix.tv.feature.player.session.PlayerBinding
import app.homeflix.tv.feature.player.session.PlayerCallbacks
import app.homeflix.tv.feature.player.session.PlayerMediaSource
import app.homeflix.tv.feature.player.session.PlayerSnapshot
import app.homeflix.tv.feature.player.session.TimelineMode
import app.homeflix.tv.feature.player.session.playbackFormatTelemetry
import app.homeflix.tv.feature.player.session.timeline
import app.homeflix.tv.feature.player.tracks.NativeAudioSelection
import app.homeflix.tv.feature.player.tracks.NativeAudioStep
import app.homeflix.tv.feature.player.tracks.NativeSubtitleSelection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TIME_UPDATE_INTERVAL_MS = 1_000L
private const val QUALITY_SAMPLE_INTERVAL_MS = 10_000L
private const val MILLISECONDS_PER_SECOND = 1_000.0
private const val MINIMUM_PLAYBACK_ADVANCE_SECONDS = 0.1
internal const val NATIVE_AUDIO_UNAVAILABLE_REASON = "native_audio_unavailable"

@androidx.annotation.OptIn(UnstableApi::class)
class ExoPlayerAdapter(
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    private val allowAutoStart: () -> Boolean = { true },
) {
    fun bind(callbacks: PlayerCallbacks): PlayerBinding {
        var disposed = false
        var lastPositionSeconds = 0.0
        var timeline = PlaybackTimeline(TimelineMode.ABSOLUTE_ITEM, originSeconds = 0.0)
        val qualityMonitor = PlaybackQualityMonitor()
        val subtitles = NativeSubtitleSelection()
        val audioSelection = NativeAudioSelection()
        val startGate = PlaybackStartGate(allowAutoStart)

        fun reportedPlayWhenReady(): Boolean = if (startGate.isHeld) startGate.intent else player.playWhenReady

        fun applyAudioSelection(tracks: Tracks) {
            when (val step = audioSelection.evaluate(tracks, ready = player.playbackState == Player.STATE_READY)) {
                is NativeAudioStep.Override -> overrideAudio(step)
                NativeAudioStep.Confirmed -> if (startGate.release()) player.play()
                is NativeAudioStep.Unavailable -> callbacks.onError(nativeAudioUnavailable(step))
                NativeAudioStep.Idle, NativeAudioStep.Waiting -> Unit
            }
        }

        val listener =
            object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (disposed) return
                    callbacks.onPlaybackStateChange(playbackEngineState(playbackState), reportedPlayWhenReady())
                    when (playbackState) {
                        Player.STATE_READY -> {
                            callbacks.onReady(timeline.itemDurationSeconds(durationSeconds()))
                            applyAudioSelection(player.currentTracks)
                        }
                        Player.STATE_ENDED -> callbacks.onEnded()
                        else -> Unit
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (disposed) return
                    callbacks.onPlayingChange(isPlaying)
                }

                override fun onPlayWhenReadyChanged(
                    playWhenReady: Boolean,
                    reason: Int,
                ) {
                    if (disposed) return
                    callbacks.onPlaybackStateChange(playbackEngineState(player.playbackState), reportedPlayWhenReady())
                }

                override fun onTracksChanged(tracks: Tracks) {
                    if (disposed) return
                    applyAudioSelection(tracks)
                    subtitles.evaluate(tracks)?.let(::selectSubtitleGroup)
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (!disposed && reason == Player.DISCONTINUITY_REASON_SEEK) {
                        callbacks.onSeek(timeline.itemPositionSeconds(newPosition.positionMs / MILLISECONDS_PER_SECOND))
                    }
                }

                override fun onRenderedFirstFrame() {
                    if (disposed) return
                    callbacks.onFirstFrame()
                }

                override fun onCues(cueGroup: CueGroup) {
                    if (disposed) return
                    callbacks.onSubtitleCues(cueGroup.cues)
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (disposed) return
                    callbacks.onError(playerErrorDetails(error))
                }
            }
        val analyticsListener =
            object : AnalyticsListener {
                override fun onVideoInputFormatChanged(
                    eventTime: AnalyticsListener.EventTime,
                    format: androidx.media3.common.Format,
                    decoderReuseEvaluation: DecoderReuseEvaluation?,
                ) {
                    if (disposed) return
                    callbacks.onFormatSelected("video", playbackFormatTelemetry("video", format))
                }

                override fun onAudioInputFormatChanged(
                    eventTime: AnalyticsListener.EventTime,
                    format: androidx.media3.common.Format,
                    decoderReuseEvaluation: DecoderReuseEvaluation?,
                ) {
                    if (disposed) return
                    callbacks.onFormatSelected("audio", playbackFormatTelemetry("audio", format))
                }

                override fun onVideoDecoderInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long,
                ) {
                    if (disposed) return
                    callbacks.onDecoderInitialized("video", decoderName)
                }

                override fun onAudioDecoderInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long,
                ) {
                    if (disposed) return
                    callbacks.onDecoderInitialized("audio", decoderName)
                }
            }
        player.addListener(listener)
        player.addAnalyticsListener(analyticsListener)
        player.addAnalyticsListener(qualityMonitor)

        val qualityTicker =
            scope.launch {
                while (isActive) {
                    delay(QUALITY_SAMPLE_INTERVAL_MS)
                    if (!disposed) callbacks.onPlaybackQuality(qualityMonitor.takeSample(player.videoDecoderCounters))
                }
            }

        val ticker: Job =
            scope.launch {
                while (isActive) {
                    if (!disposed) {
                        val positionSeconds =
                            timeline.itemPositionSeconds(player.currentPosition / MILLISECONDS_PER_SECOND)
                        val advanced = positionSeconds > lastPositionSeconds + MINIMUM_PLAYBACK_ADVANCE_SECONDS
                        lastPositionSeconds = positionSeconds
                        callbacks.onTimeUpdate(
                            positionSeconds = positionSeconds,
                            durationSeconds = timeline.itemDurationSeconds(durationSeconds()),
                            bufferedSeconds =
                                timeline.itemPositionSeconds(player.bufferedPosition / MILLISECONDS_PER_SECOND),
                            playbackAdvanced = advanced && player.isPlaying,
                        )
                    }
                    delay(TIME_UPDATE_INTERVAL_MS)
                }
            }

        return object : PlayerBinding {
            override suspend fun load(
                source: PlayerMediaSource,
                startSeconds: Double,
            ) {
                if (disposed) return
                player.trackSelectionParameters =
                    player.trackSelectionParameters
                        .buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .build()
                timeline = source.timeline(startSeconds)
                qualityMonitor.takeSample()
                if (audioSelection.pending) startGate.hold()
                val builder = MediaItem.Builder().setUri(source.url)
                if (source.hls) builder.setMimeType(MimeTypes.APPLICATION_M3U8)
                player.setMediaItem(builder.build())
                player.prepare()
                player.seekTo((timeline.playerPositionSeconds(startSeconds) * MILLISECONDS_PER_SECOND).toLong())
                player.playWhenReady = startGate.requestPlay()
                lastPositionSeconds = startSeconds
            }

            override fun play() {
                if (startGate.requestPlay()) player.play()
            }

            override fun pause() {
                startGate.requestPause()
                player.pause()
            }

            override fun seekTo(seconds: Double) {
                val playerPositionSeconds = timeline.playerPositionSeconds(seconds)
                player.seekTo((playerPositionSeconds * MILLISECONDS_PER_SECOND).toLong().coerceAtLeast(0))
            }

            override fun selectNativeAudioTrack(typeOrdinal: Int) {
                audioSelection.request(typeOrdinal)
                applyAudioSelection(player.currentTracks)
            }

            override fun selectNativeSubtitleTrack(typeOrdinal: Int?) {
                subtitles.request(typeOrdinal)
                if (typeOrdinal == null) {
                    player.trackSelectionParameters =
                        player.trackSelectionParameters
                            .buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                } else {
                    subtitles.evaluate(player.currentTracks)?.let(::selectSubtitleGroup)
                }
            }

            override fun snapshot(): PlayerSnapshot =
                PlayerSnapshot(
                    positionSeconds =
                        timeline.itemPositionSeconds(player.currentPosition / MILLISECONDS_PER_SECOND),
                    durationSeconds = timeline.itemDurationSeconds(durationSeconds()),
                    isPaused = !reportedPlayWhenReady(),
                )

            override fun dispose() {
                if (disposed) return
                disposed = true
                audioSelection.clear()
                ticker.cancel()
                qualityTicker.cancel()
                player.removeListener(listener)
                player.removeAnalyticsListener(analyticsListener)
                player.removeAnalyticsListener(qualityMonitor)
                player.pause()
                player.stop()
                player.clearMediaItems()
            }
        }
    }

    private fun durationSeconds(): Double {
        val duration = player.duration
        return if (duration == C.TIME_UNSET) 0.0 else duration / MILLISECONDS_PER_SECOND
    }

    private fun playbackEngineState(playbackState: Int): PlaybackEngineState =
        when (playbackState) {
            Player.STATE_BUFFERING -> PlaybackEngineState.BUFFERING
            Player.STATE_READY -> PlaybackEngineState.READY
            Player.STATE_ENDED -> PlaybackEngineState.ENDED
            else -> PlaybackEngineState.IDLE
        }

    private fun overrideAudio(step: NativeAudioStep.Override) {
        player.trackSelectionParameters =
            player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .setOverrideForType(TrackSelectionOverride(step.group, step.trackIndex))
                .build()
    }

    private fun selectSubtitleGroup(group: TrackGroup) {
        player.trackSelectionParameters =
            player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group, 0))
                .build()
    }

    private fun nativeAudioUnavailable(step: NativeAudioStep.Unavailable): PlayerErrorDetails =
        PlayerErrorDetails(
            reason = NATIVE_AUDIO_UNAVAILABLE_REASON,
            telemetry =
                mapOf(
                    "errorType" to "native_audio",
                    "errorName" to NATIVE_AUDIO_UNAVAILABLE_REASON,
                    "audioIndex" to step.ordinal,
                    "audioCount" to step.available,
                ),
        )
}
