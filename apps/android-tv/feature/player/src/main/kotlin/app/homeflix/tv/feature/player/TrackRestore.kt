package app.homeflix.tv.feature.player

import kotlinx.coroutines.CancellationException

internal fun PlaybackRuntime.restoreAudio() {
    val previous = previousAudio
    previousAudio = null
    update {
        it.copy(
            tracks = it.tracks.copy(selectedAudioTrack = previous),
            notice = PlaybackNotice.AUDIO_SWITCH_FAILED,
        )
    }
}

internal suspend fun PlaybackRuntime.restoreTracks(
    previous: TrackOverride,
    resumeTicks: Long,
): Boolean =
    try {
        val restored = negotiateNext(resumeTicks, previous, preferredSourceId = previous.mediaSourceId)
        loadAccepted(restored, paused = !state.value.playWhenReady)
        update { it.copy(notice = PlaybackNotice.AUDIO_SWITCH_FAILED) }
        true
    } catch (failure: CancellationException) {
        throw failure
    } catch (_: Exception) {
        false
    }
