package app.homeflix.tv.feature.player.tracks

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@androidx.annotation.OptIn(UnstableApi::class)
class NativeAudioSelectionTest {
    private val selection = NativeAudioSelection()

    @Test
    fun `should wait until audio groups are known`() {
        selection.request(1)

        assertEquals(NativeAudioStep.Waiting, selection.evaluate(Tracks.EMPTY))
        assertTrue(selection.pending)
        assertEquals(NativeAudioStep.Unavailable(1, 0), selection.evaluate(Tracks.EMPTY, ready = true))
        assertFalse(selection.pending)
    }

    @Test
    fun `should map ordinal across groups with multiple tracks`() {
        val first = audioGroup(trackCount = 2, selected = 0)
        val second = audioGroup(trackCount = 1)
        selection.request(2)

        val step = selection.evaluate(Tracks(listOf(first, second)))

        assertEquals(NativeAudioStep.Override(second.mediaTrackGroup, 0), step)
    }

    @Test
    fun `should confirm once when requested track is selected`() {
        val group = audioGroup(trackCount = 2, selected = 1)
        val tracks = Tracks(listOf(group))
        selection.request(1)

        val first = selection.evaluate(tracks)
        val second = selection.evaluate(tracks)

        assertEquals(NativeAudioStep.Confirmed, first)
        assertEquals(NativeAudioStep.Idle, second)
        assertFalse(selection.pending)
    }

    @Test
    fun `should report unavailable once when ordinal exceeds tracks`() {
        val tracks = Tracks(listOf(audioGroup(trackCount = 2, selected = 0)))
        selection.request(3)

        val first = selection.evaluate(tracks)
        val second = selection.evaluate(tracks)

        assertEquals(NativeAudioStep.Unavailable(ordinal = 3, available = 2), first)
        assertEquals(NativeAudioStep.Idle, second)
    }

    @Test
    fun `should report unavailable for unsupported track`() {
        val tracks = Tracks(listOf(audioGroup(trackCount = 2, selected = 0, supported = false)))
        selection.request(1)

        assertEquals(NativeAudioStep.Unavailable(ordinal = 1, available = 2), selection.evaluate(tracks))
    }

    @Test
    fun `should drop request on clear`() {
        selection.request(1)

        selection.clear()

        assertFalse(selection.pending)
        assertEquals(NativeAudioStep.Idle, selection.evaluate(Tracks(listOf(audioGroup(trackCount = 2)))))
    }

    private fun audioGroup(
        trackCount: Int,
        selected: Int? = null,
        supported: Boolean = true,
    ): Tracks.Group {
        val formats =
            Array(trackCount) { index ->
                Format
                    .Builder()
                    .setId("audio-$index")
                    .setSampleMimeType(MimeTypes.AUDIO_AAC)
                    .build()
            }
        val support = IntArray(trackCount) { if (supported) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_TYPE }
        val selectedFlags = BooleanArray(trackCount) { it == selected }
        return Tracks.Group(TrackGroup(*formats), false, support, selectedFlags)
    }
}
