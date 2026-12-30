package app.homeflix.tv.feature.player.recovery

import app.homeflix.tv.feature.player.PlayMethod
import app.homeflix.tv.feature.player.controls.PlaybackStatus
import app.homeflix.tv.feature.player.session.RuntimeFixture
import app.homeflix.tv.feature.player.session.fixtureStream
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SourceRecoveryTest {
    @Test
    fun `should recover on player error excluding failed source`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            fixture.bindings
                .single()
                .callbacks
                .onPlayingChange(true)
            runCurrent()

            fixture.bindings
                .single()
                .callbacks
                .onError(
                    PlayerErrorDetails(
                        reason = "ERROR_CODE_DECODING_FAILED",
                        telemetry =
                            mapOf(
                                "errorType" to "MediaCodecVideoDecoderException",
                                "errorCode" to 4_003,
                                "errorName" to "ERROR_CODE_DECODING_FAILED",
                                "errorMessage" to
                                    "renderer=MediaCodecVideoRenderer; decoder=c2.android.hevc.decoder; " +
                                    "diagnostic=android.media.MediaCodec.error_neg_2147483648",
                            ),
                    ),
                )
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertEquals(setOf("source-1"), fixture.negotiations[1].excludedSourceIds)
            assertTrue(fixture.bindings.first().disposed)
            assertEquals(2, fixture.bindings.size)
            assertEquals(2, fixture.runtime.snapshot.value.pipeline.attempt)
            val failureEvent =
                fixture.telemetryEvents.single { event ->
                    event["event"]?.jsonPrimitive?.content == "player_failed"
                }
            assertEquals("MediaCodecVideoDecoderException", failureEvent.getValue("errorType").jsonPrimitive.content)
            assertEquals(4_003, failureEvent.getValue("errorCode").jsonPrimitive.int)
            assertEquals("ERROR_CODE_DECODING_FAILED", failureEvent.getValue("errorName").jsonPrimitive.content)
            assertTrue(
                failureEvent
                    .getValue("errorMessage")
                    .jsonPrimitive.content
                    .contains("c2.android.hevc.decoder"),
            )
            assertEquals(0, failureEvent.getValue("elapsedMs").jsonPrimitive.int)
        }

    @Test
    fun `should recover from backward reset using last confirmed position`() =
        runTest {
            val fixture = RuntimeFixture(this)
            val binding =
                fixture.startPlayingAt(
                    positionSeconds = 600.0,
                    durationSeconds = 1_000.0,
                    bufferedSeconds = 650.0,
                )
            binding.callbacks.onTimeUpdate(
                positionSeconds = 0.0,
                durationSeconds = 0.0,
                bufferedSeconds = 0.0,
                playbackAdvanced = false,
            )
            runCurrent()

            fixture.assertRecoveredAt(startTimeTicks = 6_000_000_000L)
        }

    @Test
    fun `should recover when startup remains buffering`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            binding.callbacks.onPlaybackStateChange(PlaybackEngineState.BUFFERING, playWhenReady = true)
            fixture.nowMs = 30_000
            binding.callbacks.onTimeUpdate(
                positionSeconds = 12.0,
                durationSeconds = 1_000.0,
                bufferedSeconds = 12.0,
                playbackAdvanced = false,
            )
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertEquals(setOf("source-1"), fixture.negotiations.last().excludedSourceIds)
        }

    @Test
    fun `should recover when source ends before expected runtime`() =
        runTest {
            val fixture = RuntimeFixture(this, runTimeTicks = 10_000_000_000L)
            val binding =
                fixture.startPlayingAt(
                    positionSeconds = 600.0,
                    durationSeconds = 1_000.0,
                    bufferedSeconds = 600.0,
                )
            binding.callbacks.onEnded()
            runCurrent()

            fixture.assertRecoveredAt(startTimeTicks = 6_000_000_000L)
        }

    @Test
    fun `should fail when recovery has no source left`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            fixture.bindings
                .single()
                .callbacks
                .onPlayingChange(true)
            runCurrent()
            fixture.failNextNegotiation = true

            fixture.bindings
                .single()
                .callbacks
                .onError(PlayerErrorDetails(reason = "decoder failed"))
            runCurrent()

            val snapshot = fixture.runtime.snapshot.value
            assertEquals(PlaybackStatus.FAILED, snapshot.status)
            assertEquals("Playback could not be prepared", snapshot.reason)
        }

    @Test
    fun `should continue startup after selected source is rejected`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.rejectNextNegotiation = true

            fixture.runtime.start()
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertEquals(setOf("source-3"), fixture.negotiations.last().excludedSourceIds)
            assertEquals(PlaybackStatus.LOADING, fixture.runtime.snapshot.value.status)
            assertNull(fixture.runtime.snapshot.value.reason)
            assertEquals(1, fixture.bindings.size)
            val rejection =
                fixture.telemetryEvents.single { event ->
                    event["event"]?.jsonPrimitive?.content == "source_release_rejected"
                }
            assertEquals(409, rejection.getValue("httpStatus").jsonPrimitive.int)
            assertEquals("delivery_rejected", rejection.getValue("failureReason").jsonPrimitive.content)
        }

    @Test
    fun `should keep terminal startup details out of user state`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.failNextNegotiation = true

            fixture.runtime.start()
            runCurrent()

            assertEquals(PlaybackStatus.FAILED, fixture.runtime.snapshot.value.status)
            assertEquals("Playback could not be prepared", fixture.runtime.snapshot.value.reason)
            val failure =
                fixture.telemetryEvents.single { event ->
                    event["event"]?.jsonPrimitive?.content == "playback_failed"
                }
            assertEquals("NoCompatibleSourceException", failure.getValue("errorType").jsonPrimitive.content)
            assertEquals("no compatible playback source", failure.getValue("errorMessage").jsonPrimitive.content)
        }

    @Test
    fun `should exclude arbitrary exception text from terminal telemetry`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.negotiationFailure = IllegalStateException("https://server/stream?api_key=fake-secret")

            fixture.runtime.start()
            runCurrent()

            val failure = fixture.telemetryEvents.single { it["event"]?.jsonPrimitive?.content == "playback_failed" }
            assertEquals("IllegalStateException", failure.getValue("errorType").jsonPrimitive.content)
            assertFalse(failure.toString().contains("fake-secret"))
        }

    @Test
    fun `should retry a stalled source once after the others fail`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.availableSources = setOf("source-1")
            fixture.runtime.start()

            fixture.stall()
            runCurrent()
            assertEquals("source-1", fixture.negotiations.last().preferredMediaSourceId)
            assertEquals(2, fixture.bindings.size)

            fixture.stall()
            runCurrent()
            assertEquals(2, fixture.bindings.size)
            assertEquals(PlaybackStatus.FAILED, fixture.runtime.snapshot.value.status)
        }

    @Test
    fun `should stay paused after recovery`() =
        runTest {
            val fixture = RuntimeFixture(this)
            val binding = fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.runtime.pause()

            binding.callbacks.onError(PlayerErrorDetails(reason = "decoder_failed"))
            runCurrent()

            assertEquals(2, fixture.bindings.size)
            assertTrue(fixture.bindings.last().isPaused)
        }

    @Test
    fun `should keep a pause made during recovery`() =
        runTest {
            val fixture = RuntimeFixture(this)
            val binding = fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.beforeNegotiation = { fixture.runtime.togglePlayback() }

            binding.callbacks.onError(PlayerErrorDetails(reason = "decoder_failed"))
            runCurrent()

            assertTrue(fixture.bindings.last().isPaused)
        }

    @Test
    fun `should try an equal track when the first audio is unsupported`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.extraStreams = listOf(fixtureStream(index = 4, type = "Audio", language = "eng", channels = 2))
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            val unavailable = PlayerErrorDetails(reason = "native_audio_unavailable")

            binding.callbacks.onError(unavailable)
            runCurrent()

            assertEquals(listOf(0, 2), binding.nativeAudioSelections)
            assertEquals(
                4,
                fixture.runtime.snapshot.value.tracks.selectedAudioTrack
                    ?.streamIndex,
            )
            assertEquals(1, fixture.negotiations.size)

            binding.callbacks.onError(unavailable)
            runCurrent()
            assertEquals(setOf("source-1"), fixture.negotiations.last().excludedSourceIds)
        }

    @Test
    fun `should keep a stalled source for later when the server fails`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            fixture.negotiationFailure = IllegalStateException("server failed")

            fixture.stall()
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertEquals(PlaybackStatus.FAILED, fixture.runtime.snapshot.value.status)
        }

    @Test
    fun `should retry a stuck source after an audio switch got stuck`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.TRANSCODE)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.returnedSource = "source-1"
            val stuck =
                PlayerErrorDetails(reason = "ERROR_CODE_TIMEOUT", telemetry = mapOf("errorType" to "playback"))
            fixture.runtime.selectAudioTrack(
                fixture.runtime.snapshot.value.tracks.audioTracks
                    .last(),
            )
            repeat(2) {
                fixture.bindings
                    .last()
                    .callbacks
                    .onError(stuck)
                runCurrent()
            }

            assertEquals("source-1", fixture.negotiations.last().preferredMediaSourceId)
            assertEquals(emptySet<String>(), fixture.negotiations.last().excludedSourceIds)
            assertEquals(4, fixture.bindings.size)
        }

    private fun RuntimeFixture.stall() {
        val callbacks = bindings.last().callbacks
        callbacks.onPlaybackStateChange(PlaybackEngineState.BUFFERING, playWhenReady = true)
        nowMs += 30_000
        callbacks.onTimeUpdate(
            positionSeconds = 30.0,
            durationSeconds = 1_000.0,
            bufferedSeconds = 30.0,
            playbackAdvanced = false,
        )
    }

    @Test
    fun `should reopen a stream for a rewind made during recovery`() =
        runTest {
            val fixture = RuntimeFixture(this, PlayMethod.DIRECT_STREAM)
            fixture.progressive = true
            val binding = fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.beforeNegotiation = {
                fixture.beforeNegotiation = {}
                fixture.runtime.seekTo(5.0)
            }

            binding.callbacks.onError(PlayerErrorDetails(reason = "decoder_failed"))
            runCurrent()

            assertEquals(50_000_000L, fixture.negotiations.last().startTimeTicks)
            assertEquals(5.0, fixture.bindings.last().loadedStartSeconds)
        }

    @Test
    fun `should hide the loading steps when a paused source is ready`() =
        runTest {
            val fixture = RuntimeFixture(this)
            val binding = fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.runtime.pause()
            binding.callbacks.onError(PlayerErrorDetails(reason = "decoder_failed"))
            runCurrent()

            fixture.bindings
                .last()
                .callbacks
                .onReady(100.0)

            val current = fixture.runtime.snapshot.value
            assertFalse(current.pipeline.visible)
            assertEquals(PlaybackStatus.PAUSED, current.status)
        }

    @Test
    fun `should stay closed when recovery fails after the close`() =
        runTest {
            val fixture = RuntimeFixture(this)
            val binding = fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.beforeNegotiation = {
                fixture.runtime.stop()
                fixture.failNextNegotiation = true
            }

            binding.callbacks.onError(PlayerErrorDetails(reason = "decoder_failed"))
            runCurrent()

            assertEquals(PlaybackStatus.ENDED, fixture.runtime.snapshot.value.status)
        }

    @Test
    fun `should stay paused after a second failure`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.runtime.pause()
            fixture.holdAudioStart = true

            repeat(2) {
                fixture.bindings
                    .last()
                    .callbacks
                    .onError(PlayerErrorDetails(reason = "decoder_failed"))
                runCurrent()
            }

            assertEquals(3, fixture.bindings.size)
            assertTrue(fixture.bindings.last().isPaused)
            assertFalse(fixture.runtime.snapshot.value.playWhenReady)
        }

    @Test
    fun `should stay closed when a source is rejected after the close`() =
        runTest {
            val fixture = RuntimeFixture(this)
            val binding = fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.beforeNegotiation = {
                fixture.runtime.stop()
                fixture.rejectNextNegotiation = true
            }

            binding.callbacks.onError(PlayerErrorDetails(reason = "decoder_failed"))
            runCurrent()

            assertEquals(PlaybackStatus.ENDED, fixture.runtime.snapshot.value.status)
            assertEquals(2, fixture.negotiations.size)
        }
}
