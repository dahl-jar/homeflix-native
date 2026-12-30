package app.homeflix.tv.feature.player.session

import app.homeflix.tv.feature.player.TrackOverride
import app.homeflix.tv.feature.player.tracks.overrideTracks
import app.homeflix.tv.feature.player.tracks.selectedAudioIndex
import app.homeflix.tv.feature.player.tracks.selectedSubtitleIndex

internal suspend fun PlaybackRuntime.negotiateAtSeek(
    resumeTicks: Long,
    negotiate: suspend (Long) -> AcceptedPlayback,
): AcceptedPlayback {
    var target = requestedSeek
    var next = negotiate(target?.let(::secondsToTicks) ?: resumeTicks)
    while (!closed && requestedSeek != target) {
        target = requestedSeek
        if (target != null && next.videoSource.timeline(next.startSeconds).requiresNewStream(target)) {
            next = negotiate(secondsToTicks(target))
        }
    }
    return next
}

private fun secondsToTicks(seconds: Double): Long = (seconds * SESSION_TICKS_PER_SECOND).toLong()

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
