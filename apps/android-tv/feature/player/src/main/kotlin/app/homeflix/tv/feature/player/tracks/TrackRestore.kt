package app.homeflix.tv.feature.player.tracks

import app.homeflix.tv.feature.player.TrackOverride
import app.homeflix.tv.feature.player.recovery.negotiateNext
import app.homeflix.tv.feature.player.session.PlaybackNotice
import app.homeflix.tv.feature.player.session.PlaybackRuntime
import app.homeflix.tv.feature.player.session.loadAccepted
import app.homeflix.tv.feature.player.session.negotiateAtSeek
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
        val restored =
            negotiateAtSeek(resumeTicks) { negotiateNext(it, previous, preferredSourceId = previous.mediaSourceId) }
        loadAccepted(restored, requestedSeek, paused = !state.value.playWhenReady)
        update { it.copy(notice = PlaybackNotice.AUDIO_SWITCH_FAILED) }
        true
    } catch (failure: CancellationException) {
        throw failure
    } catch (_: Exception) {
        false
    }
