package app.homeflix.tv.feature.player.session

import androidx.media3.common.text.Cue
import app.homeflix.tv.feature.player.MediaSourceDto
import app.homeflix.tv.feature.player.PlayableItem
import app.homeflix.tv.feature.player.SessionContext
import app.homeflix.tv.feature.player.controls.PlaybackStatus
import app.homeflix.tv.feature.player.recovery.PlaybackEngineState
import app.homeflix.tv.feature.player.recovery.PlayerErrorDetails
import app.homeflix.tv.feature.player.tracks.TrackKind
import app.homeflix.tv.feature.player.tracks.isSelectableTrack
import app.homeflix.tv.feature.player.tracks.playbackTrackLabels

data class PlaybackTrack(
    val label: String,
    val language: String?,
    val streamIndex: Int,
    val typeOrdinal: Int,
    val isExternal: Boolean,
)

data class TrackCatalog(
    val audioTracks: List<PlaybackTrack>,
    val subtitleTracks: List<PlaybackTrack>,
    val selectedAudioTrack: PlaybackTrack?,
    val selectedSubtitleTrack: PlaybackTrack?,
)

data class PlaybackSnapshot(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val playWhenReady: Boolean = true,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val bufferedSeconds: Double = 0.0,
    val tracks: TrackCatalog = TrackCatalog(emptyList(), emptyList(), null, null),
    val subtitleCues: List<Cue> = emptyList(),
    val pipeline: PipelineProgress = PipelineProgress(),
    val reason: String? = null,
    val notice: PlaybackNotice? = null,
)

data class PlayerSnapshot(
    val positionSeconds: Double,
    val durationSeconds: Double,
    val isPaused: Boolean,
)

interface PlaybackDiagnosticCallbacks {
    fun onFormatSelected(
        trackType: String,
        fields: Map<String, Any?>,
    )

    fun onDecoderInitialized(
        trackType: String,
        decoderName: String,
    )

    fun onPlaybackQuality(summary: String)
}

interface PlayerCallbacks : PlaybackDiagnosticCallbacks {
    fun onReady(durationSeconds: Double)

    fun onPlayingChange(isPlaying: Boolean)

    fun onPlaybackStateChange(
        state: PlaybackEngineState,
        playWhenReady: Boolean,
    )

    fun onSeek(positionSeconds: Double)

    fun onFirstFrame()

    fun onSubtitleCues(cues: List<Cue>)

    fun onTimeUpdate(
        positionSeconds: Double,
        durationSeconds: Double,
        bufferedSeconds: Double,
        playbackAdvanced: Boolean,
    )

    fun onEnded()

    fun onError(error: PlayerErrorDetails)
}

interface PlayerBinding {
    suspend fun load(
        source: PlayerMediaSource,
        startSeconds: Double,
    )

    fun play()

    fun pause()

    fun seekTo(seconds: Double)

    fun selectNativeAudioTrack(typeOrdinal: Int)

    fun selectNativeSubtitleTrack(typeOrdinal: Int?)

    fun snapshot(): PlayerSnapshot

    fun dispose()
}

fun trackCatalog(
    mediaSource: MediaSourceDto,
    audioStreamIndex: Int,
    subtitleStreamIndex: Int,
): TrackCatalog {
    val audioTracks = selectableTracks(mediaSource, "Audio", TrackKind.AUDIO)
    val subtitleTracks = selectableTracks(mediaSource, "Subtitle", TrackKind.SUBTITLE)
    return TrackCatalog(
        audioTracks = audioTracks,
        subtitleTracks = subtitleTracks,
        selectedAudioTrack = audioTracks.find { it.streamIndex == audioStreamIndex },
        selectedSubtitleTrack = subtitleTracks.find { it.streamIndex == subtitleStreamIndex },
    )
}

private fun selectableTracks(
    mediaSource: MediaSourceDto,
    streamType: String,
    kind: TrackKind,
): List<PlaybackTrack> {
    val typeStreams = mediaSource.mediaStreams.filter { it.type == streamType }
    val selectable = typeStreams.filter { isSelectableTrack(it, kind) }
    val labels = playbackTrackLabels(selectable, kind)
    return selectable.mapIndexed { index, stream ->
        PlaybackTrack(
            label = labels[index],
            language = stream.language,
            streamIndex = stream.index,
            typeOrdinal = typeStreams.indexOf(stream),
            isExternal = stream.isExternal == true,
        )
    }
}

data class PlaybackStartRequest(
    val item: PlayableItem,
    val userId: String,
    val startTimeTicks: Long,
    val preferredMediaSourceId: String? = null,
)

class PlaybackRuntimeDependencies(
    val negotiate: suspend (NegotiationRequest, (PipelineEvent) -> Unit) -> AcceptedPlayback,
    val bindPlayer: (PlayerCallbacks) -> PlayerBinding,
    val createReporter: (SessionContext) -> PlaybackSessionReporter,
    val telemetry: PlaybackTelemetry,
    val pipeline: PlaybackPipelineIds,
    val monitoring: PlaybackRuntimeMonitoring = PlaybackRuntimeMonitoring(),
)

data class PlaybackRuntimeMonitoring(
    val nowMs: () -> Long = android.os.SystemClock::elapsedRealtime,
    val memoryUsage: (() -> PlaybackMemoryUsage)? = null,
)
