package app.homeflix.tv.feature.player.tracks

import androidx.media3.common.text.Cue
import app.homeflix.tv.feature.player.PlayMethod
import app.homeflix.tv.feature.player.controls.PlaybackStatus
import app.homeflix.tv.feature.player.session.RuntimeFixture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ManualSubtitleSwitchTest {
    @Test
    fun `should disable subtitles when a manual native selection throws`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            binding.callbacks.onPlayingChange(true)
            binding.subtitleSelectionFailure = IllegalArgumentException("track unavailable")

            fixture.runtime.selectSubtitleTrack(
                fixture.runtime.snapshot.value.tracks.subtitleTracks
                    .single(),
            )

            assertFalse(binding.disposed)
            assertEquals(listOf(null, null), binding.nativeSubtitleSelections)
            assertNull(fixture.runtime.snapshot.value.tracks.selectedSubtitleTrack)
            assertEquals(PlaybackStatus.PLAYING, fixture.runtime.snapshot.value.status)
        }

    @Test
    fun `should disable subtitles when preparation fails`() =
        runTest {
            val fixture = RuntimeFixture(this, playMethodOverride = PlayMethod.TRANSCODE)
            fixture.initialSubtitleStreamIndex = 3
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            binding.callbacks.onPlayingChange(true)
            binding.callbacks.onSubtitleCues(listOf(Cue.Builder().setText("Visible").build()))
            fixture.negotiationFailure = IllegalStateException("https://private.test/secret")
            runCurrent()

            val selectedTrack = checkNotNull(fixture.runtime.snapshot.value.tracks.selectedSubtitleTrack)
            fixture.runtime.selectSubtitleTrack(selectedTrack.copy(streamIndex = 4, typeOrdinal = 1))
            runCurrent()

            val snapshot = fixture.runtime.snapshot.value
            assertFalse(binding.disposed)
            assertEquals(1, fixture.bindings.size)
            assertEquals(listOf("start"), fixture.sessionGateway.calls)
            assertEquals(PlaybackStatus.PLAYING, snapshot.status)
            assertNull(snapshot.tracks.selectedSubtitleTrack)
            assertEquals(emptyList<Cue>(), snapshot.subtitleCues)
            assertEquals(listOf(0, null), binding.nativeSubtitleSelections)
            assertFalse(snapshot.pipeline.visible)
            assertNull(snapshot.reason)
            val failure =
                fixture.telemetryEvents.single {
                    it["event"]?.jsonPrimitive?.content == "subtitle_switch_failed"
                }
            assertFalse(failure.toString().contains("private.test"))
        }

    @Test
    fun `should avoid replacement after exit during preparation`() =
        runTest {
            val fixture = RuntimeFixture(this, playMethodOverride = PlayMethod.TRANSCODE)
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            val prepared = CompletableDeferred<Unit>()
            fixture.beforeNegotiation = { prepared.await() }
            val switch =
                launch {
                    fixture.runtime.selectSubtitleTrack(
                        fixture.runtime.snapshot.value.tracks.subtitleTracks
                            .single(),
                    )
                }
            runCurrent()

            assertFalse(binding.disposed)
            fixture.runtime.stop()
            prepared.complete(Unit)
            switch.join()

            assertTrue(binding.disposed)
            assertEquals(1, fixture.bindings.size)
            assertEquals(PlaybackStatus.ENDED, fixture.runtime.snapshot.value.status)
        }
}
