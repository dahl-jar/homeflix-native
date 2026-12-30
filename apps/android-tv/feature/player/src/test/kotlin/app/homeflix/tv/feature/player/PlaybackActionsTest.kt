package app.homeflix.tv.feature.player

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlaybackActionsTest {
    @Test
    fun `should retain the playing track when a native override is unavailable`() =
        runTest {
            val fixture = RuntimeFixture(this)
            val binding = fixture.startPlayingAt(30.0, 100.0, 40.0)
            val tracks = fixture.runtime.snapshot.value.tracks

            fixture.runtime.selectAudioTrack(tracks.audioTracks.last())
            binding.callbacks.onError(PlayerErrorDetails(reason = "native_audio_unavailable"))
            testScheduler.runCurrent()

            val current = fixture.runtime.snapshot.value
            assertEquals(PlaybackNotice.AUDIO_SWITCH_FAILED, current.notice)
            assertEquals(tracks.selectedAudioTrack, current.tracks.selectedAudioTrack)
            assertFalse(binding.disposed)
        }

    @Test
    fun `should keep playing and reporting after a failed audio switch`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            val binding = fixture.startPlayingAt(30.0, 100.0, 40.0)
            val tracks = fixture.runtime.snapshot.value.tracks.audioTracks
            fixture.failNextNegotiation = true

            fixture.runtime.selectAudioTrack(tracks.last())
            val current = fixture.runtime.snapshot.value
            fixture.runtime.dismissNotice()
            fixture.runtime.pause()
            testScheduler.runCurrent()

            assertEquals(PlaybackStatus.PLAYING, current.status)
            assertEquals(tracks.first(), current.tracks.selectedAudioTrack)
            assertEquals(PlaybackNotice.AUDIO_SWITCH_FAILED, current.notice)
            assertEquals(null, fixture.runtime.snapshot.value.notice)
            assertFalse(binding.disposed)
            val reports = fixture.sessionGateway.progress
            assertTrue(reports.single().isPaused)
        }

    @Test
    fun `should retain a rewind during progressive track negotiation`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.DIRECT_STREAM)
            fixture.progressive = true
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.beforeNegotiation = {
                fixture.beforeNegotiation = {}
                fixture.runtime.seekTo(5.0)
            }

            val tracks = fixture.runtime.snapshot.value.tracks.audioTracks
            fixture.runtime.selectAudioTrack(tracks.last())
            testScheduler.runCurrent()

            assertEquals(5.0, fixture.bindings.last().loadedStartSeconds)
            val request = fixture.negotiations.last()
            assertEquals(2, request.trackOverride?.audioStreamIndex)
            assertEquals(2, fixture.bindings.size)
        }

    @Test
    fun `should reopen a progressive stream before its origin`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.DIRECT_STREAM)
            fixture.progressive = true
            fixture.runtime.start()
            fixture.runtime.pause()

            fixture.runtime.seekTo(3.0)
            testScheduler.runCurrent()

            assertEquals(30_000_000L, fixture.negotiations.last().startTimeTicks)
            assertEquals(3.0, fixture.bindings.last().loadedStartSeconds)
            assertTrue(fixture.bindings.last().isPaused)
        }

    @Test
    fun `should keep playing from the stream origin when a rewind cannot be prepared`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.DIRECT_STREAM)
            fixture.progressive = true
            val binding = fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.failNextNegotiation = true

            fixture.runtime.seekTo(3.0)
            testScheduler.runCurrent()

            assertEquals(PlaybackStatus.PLAYING, fixture.runtime.snapshot.value.status)
            assertEquals(12.0, binding.positionSeconds)
            assertFalse(binding.disposed)
        }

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
