package app.homeflix.tv.feature.player.tracks

import androidx.media3.common.C
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks

internal sealed interface NativeAudioStep {
    data object Idle : NativeAudioStep

    data object Waiting : NativeAudioStep

    data class Override(
        val group: TrackGroup,
        val trackIndex: Int,
    ) : NativeAudioStep

    data object Confirmed : NativeAudioStep

    data class Unavailable(
        val ordinal: Int,
        val available: Int,
    ) : NativeAudioStep
}

private typealias AudioTrackRef = Pair<Tracks.Group, Int>

internal class NativeAudioSelection {
    private var requestedOrdinal: Int? = null

    val pending: Boolean
        get() = requestedOrdinal != null

    fun request(ordinal: Int) {
        requestedOrdinal = ordinal
    }

    fun clear() {
        requestedOrdinal = null
    }

    fun evaluate(
        tracks: Tracks,
        ready: Boolean = false,
    ): NativeAudioStep {
        val ordinal = requestedOrdinal ?: return NativeAudioStep.Idle
        val audioTracks =
            tracks.groups
                .filter { it.type == C.TRACK_TYPE_AUDIO }
                .flatMap { group -> (0 until group.length).map { index -> group to index } }
        val step = if (!ready && audioTracks.isEmpty()) NativeAudioStep.Waiting else stepFor(ordinal, audioTracks)
        val settled = step is NativeAudioStep.Confirmed || step is NativeAudioStep.Unavailable
        if (settled) requestedOrdinal = null
        return step
    }

    private fun stepFor(
        ordinal: Int,
        audioTracks: List<AudioTrackRef>,
    ): NativeAudioStep {
        val (group, trackIndex) =
            audioTracks.getOrNull(ordinal) ?: return NativeAudioStep.Unavailable(ordinal, audioTracks.size)
        return when {
            group.isTrackSelected(trackIndex) -> NativeAudioStep.Confirmed
            !group.isTrackSupported(trackIndex) -> NativeAudioStep.Unavailable(ordinal, audioTracks.size)
            else -> NativeAudioStep.Override(group.mediaTrackGroup, trackIndex)
        }
    }
}
