package app.homeflix.tv.feature.player.session

import app.homeflix.tv.feature.player.MediaSourceDto

data class PlaybackRequestPolicy(
    val enableDirectPlay: Boolean,
    val enableDirectStream: Boolean,
    val enableTranscoding: Boolean,
    val allowVideoStreamCopy: Boolean,
    val allowAudioStreamCopy: Boolean,
)

fun androidTvPlaybackPolicy(mediaSource: MediaSourceDto? = null): PlaybackRequestPolicy =
    PlaybackRequestPolicy(
        enableDirectPlay = mediaSource == null || mediaSource.isRemote == false && mediaSource.supportsDirectPlay,
        enableDirectStream = mediaSource?.supportsDirectStream == true,
        enableTranscoding = true,
        allowVideoStreamCopy = true,
        allowAudioStreamCopy = true,
    )
