package app.homeflix.tv.feature.player.session

import app.homeflix.tv.feature.player.PlayMethod
import app.homeflix.tv.feature.player.SessionSnapshot
import app.homeflix.tv.feature.player.controls.PlaybackStatus
import app.homeflix.tv.feature.player.recovery.PlayerErrorDetails
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    fun `should accept a rewind made during a transcoded track change`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.beforeNegotiation = {
                fixture.beforeNegotiation = {}
                fixture.runtime.seekTo(5.0)
            }

            val tracks = fixture.runtime.snapshot.value.tracks.audioTracks
            fixture.runtime.selectAudioTrack(tracks.last())
            val replacement = fixture.bindings.last().callbacks
            replacement.onFirstFrame()
            replacement.onTimeUpdate(5.0, 100.0, 10.0, true)
            testScheduler.runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertEquals(5.0, fixture.runtime.snapshot.value.positionSeconds)
        }

    @Test
    fun `should drop diagnostics from a replaced player`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            val stale = fixture.startPlayingAt(30.0, 100.0, 40.0).callbacks
            val tracks = fixture.runtime.snapshot.value.tracks.audioTracks
            fixture.runtime.selectAudioTrack(tracks.last())
            testScheduler.runCurrent()
            val events = fixture.telemetryEvents.size

            stale.onFormatSelected("video", emptyMap())
            stale.onDecoderInitialized("video", "decoder")
            stale.onPlaybackQuality("sample")
            testScheduler.runCurrent()

            assertEquals(events, fixture.telemetryEvents.size)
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

    @Test
    fun `should keep a pause and a seek made while the old stream stops`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            testScheduler.runCurrent()
            val tracks = fixture.runtime.snapshot.value.tracks.audioTracks
            fixture.sessionGateway.beforeStop = { delay(100) }

            val change = launch { fixture.runtime.selectAudioTrack(tracks.last()) }
            testScheduler.runCurrent()
            fixture.runtime.seekTo(60.0)
            fixture.runtime.pause()
            change.join()

            val replacement = fixture.bindings.last().snapshot()
            assertEquals(60.0, replacement.positionSeconds)
            assertTrue(replacement.isPaused)
        }

    @Test
    fun `should stop the old session before starting the next`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            testScheduler.runCurrent()
            fixture.sessionGateway.beforeStop = { delay(100) }

            val tracks = fixture.runtime.snapshot.value.tracks.audioTracks
            fixture.runtime.selectAudioTrack(tracks.last())
            val replacement = fixture.bindings.last()
            replacement.callbacks.onPlayingChange(true)
            testScheduler.advanceUntilIdle()

            assertEquals(listOf("start", "stop", "start"), fixture.sessionGateway.calls)
            assertEquals(1, fixture.sessionGateway.stopped.size)
        }

    @Test
    fun `should restore the previous audio when the new stream fails`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.returnedSource = "source-1"
            val tracks = fixture.runtime.snapshot.value.tracks.audioTracks
            fixture.runtime.selectAudioTrack(tracks.last())

            fixture.bindings
                .last()
                .callbacks
                .onError(PlayerErrorDetails(reason = "decoder_failed"))
            testScheduler.runCurrent()

            val request = fixture.negotiations.last()
            assertEquals(tracks.first().streamIndex, request.trackOverride?.audioStreamIndex)
            assertEquals(emptySet<String>(), request.excludedSourceIds)
            assertEquals(3, fixture.bindings.size)
            assertEquals(PlaybackNotice.AUDIO_SWITCH_FAILED, fixture.runtime.snapshot.value.notice)
        }

    @Test
    fun `should restore the previous audio when the new stream cannot load`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.nextBindingFailure = IllegalStateException("private failure")

            val tracks = fixture.runtime.snapshot.value.tracks.audioTracks
            fixture.runtime.selectAudioTrack(tracks.last())
            testScheduler.runCurrent()

            assertEquals(3, fixture.bindings.size)
            assertFalse(fixture.bindings.last().disposed)
            assertEquals(PlaybackNotice.AUDIO_SWITCH_FAILED, fixture.runtime.snapshot.value.notice)
        }

    @Test
    fun `should report the selected tracks`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            testScheduler.runCurrent()

            val tracks = fixture.runtime.snapshot.value.tracks
            fixture.runtime.selectAudioTrack(tracks.audioTracks.last())
            fixture.runtime.selectSubtitleTrack(tracks.subtitleTracks.single())
            fixture.runtime.pause()
            testScheduler.runCurrent()

            val report = fixture.sessionGateway.progress.last()
            assertEquals(2, report.audioStreamIndex)
            assertEquals(3, report.subtitleStreamIndex)
        }

    @Test
    fun `should send every old stop before the next start`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            testScheduler.runCurrent()
            val tracks = fixture.runtime.snapshot.value.tracks.audioTracks
            var wait = 200L
            fixture.sessionGateway.beforeStop = { delay(wait.also { wait = 0 }) }

            fixture.runtime.selectAudioTrack(tracks.last())
            fixture.bindings.last().positionSeconds = 50.0
            fixture.bindings
                .last()
                .callbacks
                .onSeek(50.0)
            fixture.runtime.selectSubtitleTrack(
                fixture.runtime.snapshot.value.tracks.subtitleTracks
                    .single(),
            )
            fixture.bindings
                .last()
                .callbacks
                .onPlayingChange(true)
            testScheduler.advanceUntilIdle()

            assertEquals(listOf("start", "stop", "stop", "start"), fixture.sessionGateway.calls)
            assertEquals(
                listOf(300_000_000L, 500_000_000L),
                fixture.sessionGateway.stopped.map(SessionSnapshot::positionTicks),
            )
        }

    @Test
    fun `should start paused after a pause during the old stop`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            testScheduler.runCurrent()
            fixture.sessionGateway.beforeStop = { delay(100) }
            val tracks = fixture.runtime.snapshot.value.tracks.audioTracks

            fixture.runtime.selectAudioTrack(tracks.last())
            fixture.bindings
                .last()
                .callbacks
                .onPlayingChange(true)
            fixture.runtime.pause()
            testScheduler.advanceUntilIdle()

            assertTrue(
                fixture.sessionGateway.started
                    .last()
                    .isPaused,
            )
        }

    @Test
    fun `should keep a seek made while the previous audio returns`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.returnedSource = "source-1"
            val tracks = fixture.runtime.snapshot.value.tracks.audioTracks
            fixture.runtime.selectAudioTrack(tracks.last())
            fixture.beforeNegotiation = { fixture.runtime.seekTo(60.0) }

            fixture.bindings
                .last()
                .callbacks
                .onError(PlayerErrorDetails(reason = "decoder_failed"))
            testScheduler.advanceUntilIdle()

            assertEquals(3, fixture.bindings.size)
            assertEquals(60.0, fixture.bindings.last().positionSeconds)
        }

    @Test
    fun `should keep a pause that the player does not confirm`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            binding.silent = true
            fixture.runtime.pause()

            binding.callbacks.onError(PlayerErrorDetails(reason = "decoder_failed"))
            testScheduler.advanceUntilIdle()

            assertTrue(fixture.bindings.last().isPaused)
        }

    @Test
    fun `should stay closed when the previous audio cannot return`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.nextBindingFailure = IllegalStateException("private failure")
            fixture.beforeNegotiation = {
                fixture.beforeNegotiation = {
                    fixture.runtime.stop()
                    fixture.failNextNegotiation = true
                }
            }

            fixture.runtime.selectAudioTrack(
                fixture.runtime.snapshot.value.tracks.audioTracks
                    .last(),
            )
            testScheduler.advanceUntilIdle()

            assertEquals(PlaybackStatus.ENDED, fixture.runtime.snapshot.value.status)
            assertEquals(1, fixture.sessionGateway.stopped.size)
        }

    @Test
    fun `should send waiting stops before the last one on close`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            testScheduler.runCurrent()
            var wait = 200L
            fixture.sessionGateway.beforeStop = { delay(wait.also { wait = 0 }) }
            val tracks = fixture.runtime.snapshot.value.tracks
            fixture.runtime.selectAudioTrack(tracks.audioTracks.last())
            fixture.runtime.selectSubtitleTrack(tracks.subtitleTracks.single())
            fixture.bindings.last().positionSeconds = 50.0
            fixture.bindings
                .last()
                .callbacks
                .onSeek(50.0)

            fixture.runtime.stop()

            assertEquals(3, fixture.sessionGateway.stopped.size)
            assertEquals(
                500_000_000L,
                fixture.sessionGateway.stopped
                    .last()
                    .positionTicks,
            )
        }

    @Test
    fun `should keep a seek made after the new audio did not load`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.nextBindingFailure = IllegalStateException("private failure")
            fixture.beforeNegotiation = {
                fixture.beforeNegotiation = { fixture.runtime.seekTo(60.0) }
            }

            fixture.runtime.selectAudioTrack(
                fixture.runtime.snapshot.value.tracks.audioTracks
                    .last(),
            )
            testScheduler.advanceUntilIdle()

            assertEquals(3, fixture.bindings.size)
            assertEquals(60.0, fixture.bindings.last().positionSeconds)
        }
}
