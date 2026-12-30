package app.homeflix.tv.feature.player

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlaybackActionsTest {
    @Test
    fun `should pause on toggle`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val binding = fixture.bindings.single()

            fixture.runtime.togglePlayback()

            assertTrue(binding.snapshot().isPaused)
            assertFalse(fixture.runtime.snapshot.value.playWhenReady)
        }

    @Test
    fun `should resume on toggle`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            fixture.runtime.pause()

            fixture.runtime.togglePlayback()

            assertFalse(binding.snapshot().isPaused)
            assertTrue(fixture.runtime.snapshot.value.playWhenReady)
        }

    @Test
    fun `should seek relative to position`() =
        runTest {
            val fixture = RuntimeFixture(this)
            val binding = fixture.startPlayingAt(30.0, 100.0, 30.0)

            fixture.runtime.seekBy(-20.0)
            binding.callbacks.onTimeUpdate(10.0, 100.0, 90.0, true)

            assertEquals(10.0, binding.snapshot().positionSeconds)
            assertEquals(10.0, fixture.runtime.snapshot.value.positionSeconds)
        }

    @Test
    fun `should seek to position`() =
        runTest {
            val fixture = RuntimeFixture(this)
            val binding = fixture.startPlayingAt(30.0, 100.0, 30.0)

            fixture.runtime.seekTo(10.0)
            binding.callbacks.onTimeUpdate(10.0, 100.0, 90.0, true)

            assertEquals(10.0, binding.snapshot().positionSeconds)
            assertEquals(10.0, fixture.runtime.snapshot.value.positionSeconds)
        }

    @Test
    fun `should preserve pause during track replacement`() =
        runTest {
            val fixture = RuntimeFixture(this, playMethodOverride = PlayMethod.TRANSCODE)
            fixture.runtime.start()
            fixture.runtime.pause()
            fixture.bindings.single().positionSeconds = 47.0
            val track =
                fixture.runtime.snapshot.value.tracks.subtitleTracks
                    .single()

            fixture.runtime.selectSubtitleTrack(track)

            val replacement = fixture.bindings.last().snapshot()
            assertEquals(2, fixture.bindings.size)
            assertTrue(replacement.isPaused)
            assertEquals(47.0, replacement.positionSeconds)
        }
}
