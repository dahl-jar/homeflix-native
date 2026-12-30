package app.homeflix.tv.feature.player.tracks

import androidx.media3.common.text.Cue
import app.homeflix.tv.feature.player.PlayMethod
import app.homeflix.tv.feature.player.controls.PlaybackStatus
import app.homeflix.tv.feature.player.session.RuntimeFixture
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrackChangesTest {
    @Test
    fun `should select negotiated audio before loading a full file`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.audioStreamIndex = 2

            fixture.runtime.start()

            val calls = fixture.bindings.single().calls
            assertTrue(calls.indexOf("audio:1") in 0 until calls.indexOf("load"))
        }

    @Test
    fun `should select the sole delivered audio track for transformed output`() =
        runTest {
            val fixture = RuntimeFixture(this, playMethodOverride = PlayMethod.TRANSCODE)
            fixture.audioStreamIndex = 2

            fixture.runtime.start()

            val calls = fixture.bindings.single().calls
            assertTrue(calls.indexOf("audio:0") in 0 until calls.indexOf("load"))
        }

    @Test
    fun `should switch back to the original native audio track`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val tracks = fixture.runtime.snapshot.value.tracks.audioTracks
            fixture.runtime.selectAudioTrack(tracks.last())

            fixture.runtime.selectAudioTrack(tracks.first())

            assertEquals(
                listOf(tracks.first().typeOrdinal, tracks.last().typeOrdinal, tracks.first().typeOrdinal),
                fixture.bindings.single().nativeAudioSelections,
            )
            assertEquals(tracks.first(), fixture.runtime.snapshot.value.tracks.selectedAudioTrack)
            assertEquals(1, fixture.negotiations.size)
        }

    @Test
    fun `should renegotiate subtitle override when transcoding`() =
        runTest {
            val fixture = RuntimeFixture(this, playMethodOverride = PlayMethod.TRANSCODE)
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            binding.callbacks.onPlayingChange(true)
            runCurrent()

            fixture.runtime.selectSubtitleTrack(
                fixture.runtime.snapshot.value.tracks.subtitleTracks
                    .single(),
            )
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertFalse(fixture.runtime.snapshot.value.pipeline.visible)
            val override = fixture.negotiations[1].trackOverride
            assertEquals(3, override?.subtitleStreamIndex)
            assertEquals(1, override?.audioStreamIndex)
        }

    @Test
    fun `should keep native subtitles off and clear displayed cues`() =
        runTest {
            val fixture =
                RuntimeFixture(
                    scope = this,
                    playMethodOverride = PlayMethod.DIRECT_STREAM,
                    staticDirectStream = true,
                )
            fixture.runtime.start()
            val binding = fixture.bindings.single()

            assertEquals(listOf<Int?>(null), binding.nativeSubtitleSelections)

            fixture.runtime.selectSubtitleTrack(
                fixture.runtime.snapshot.value.tracks.subtitleTracks
                    .single(),
            )
            binding.callbacks.onSubtitleCues(listOf(Cue.Builder().setText("Visible").build()))
            fixture.runtime.selectSubtitleTrack(null)

            assertEquals(1, fixture.negotiations.size)
            assertEquals(listOf(null, 0, null), binding.nativeSubtitleSelections)
            assertEquals(emptyList<Cue>(), fixture.runtime.snapshot.value.subtitleCues)
        }

    @Test
    fun `should renegotiate embedded subtitle during HLS direct stream`() =
        runTest {
            val fixture = RuntimeFixture(this, playMethodOverride = PlayMethod.DIRECT_STREAM)
            fixture.runtime.start()

            fixture.runtime.selectSubtitleTrack(
                fixture.runtime.snapshot.value.tracks.subtitleTracks
                    .single(),
            )
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertEquals(listOf<Int?>(null), fixture.bindings.first().nativeSubtitleSelections)
        }

    @Test
    fun `should stop and dispose once`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            fixture.bindings
                .single()
                .callbacks
                .onPlayingChange(true)
            runCurrent()

            fixture.runtime.stop()
            fixture.runtime.stop()
            runCurrent()

            assertEquals(PlaybackStatus.ENDED, fixture.runtime.snapshot.value.status)
            assertTrue(fixture.bindings.single().disposed)
            assertEquals(listOf("start", "stop"), fixture.sessionGateway.calls)
            assertNull(fixture.runtime.snapshot.value.reason)
        }
}
