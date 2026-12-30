package app.homeflix.tv.feature.player.tracks

import androidx.media3.common.C
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks

internal class NativeSubtitleSelection {
    private var ordinal: Int? = null

    fun request(index: Int?) {
        ordinal = index
    }

    fun evaluate(tracks: Tracks): TrackGroup? {
        val index = ordinal ?: return null
        val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        val group = groups.getOrNull(index)
        if (group != null) ordinal = null
        return group?.mediaTrackGroup
    }
}
