package app.homeflix.tv.feature.player.tracks

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

@androidx.annotation.OptIn(UnstableApi::class)
class NativeSubtitleSelectionTest {
    @Test
    fun `should apply the requested subtitle once its group arrives`() {
        val selection = NativeSubtitleSelection()
        val group = TrackGroup(Format.Builder().setSampleMimeType(MimeTypes.TEXT_VTT).build())
        val tracks = Tracks(listOf(Tracks.Group(group, false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(false))))

        selection.request(0)
        selection.evaluate(Tracks.EMPTY)

        assertEquals(group, selection.evaluate(tracks))
        assertNull(selection.evaluate(tracks))
    }
}
