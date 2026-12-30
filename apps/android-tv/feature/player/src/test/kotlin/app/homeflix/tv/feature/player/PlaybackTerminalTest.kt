package app.homeflix.tv.feature.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackTerminalTest {
    @Test
    fun `should show loading during negotiation`() =
        runTest {
            val fixture = RuntimeFixture(this)
            val release = CompletableDeferred<Unit>()
            fixture.beforeNegotiation = { release.await() }

            val starting = launch { fixture.runtime.start() }
            runCurrent()

            assertEquals(PlaybackStatus.LOADING, fixture.runtime.snapshot.value.status)
            release.complete(Unit)
            starting.join()
        }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = [1_000_000_000L])
    fun `should finish playback at expected end`(runTimeTicks: Long?) =
        runTest {
            val fixture = RuntimeFixture(this, runTimeTicks = runTimeTicks)
            val binding = fixture.startPlayingAt(99.0, 100.0, 100.0)
            runCurrent()

            binding.callbacks.onEnded()
            runCurrent()

            assertEquals(PlaybackStatus.ENDED, fixture.runtime.snapshot.value.status)
            assertTrue(binding.disposed)
            val finalSession = fixture.sessionGateway.stopped.single()
            assertEquals(990_000_000L, finalSession.positionTicks)
            val stopped = fixture.telemetryEvents.single { it["event"]?.jsonPrimitive?.content == "pipeline_stopped" }
            assertEquals("true", stopped.getValue("videoEnded").jsonPrimitive.content)
        }

    @Test
    fun `should report failed stop`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.startPlayingAt(30.0, 100.0, 40.0)
            runCurrent()

            fixture.runtime.stop(PlaybackStatus.FAILED)
            runCurrent()

            val stopped = fixture.sessionGateway.stopped.single()
            assertTrue(stopped.failed)
            assertEquals(300_000_000L, stopped.positionTicks)
            val event = fixture.telemetryEvents.single { it["event"]?.jsonPrimitive?.content == "pipeline_stopped" }
            assertEquals("false", event.getValue("videoEnded").jsonPrimitive.content)
        }

    @Test
    fun `should fail when replacement cannot load`() =
        runTest {
            val fixture = RuntimeFixture(this, playMethodOverride = PlayMethod.TRANSCODE)
            fixture.runtime.start()
            fixture.nextBindingFailure = IllegalStateException("private failure")
            val track =
                fixture.runtime.snapshot.value.tracks.subtitleTracks
                    .single()

            fixture.runtime.selectSubtitleTrack(track)
            runCurrent()

            assertEquals(PlaybackStatus.FAILED, fixture.runtime.snapshot.value.status)
            assertEquals("Playback could not be prepared", fixture.runtime.snapshot.value.reason)
            val failure =
                fixture.telemetryEvents.single {
                    it["reason"]?.jsonPrimitive?.content == "track_override_failed"
                }
            assertEquals("IllegalStateException", failure.getValue("errorType").jsonPrimitive.content)
        }

    @Test
    fun `should fail when recovery source cannot load`() =
        runTest {
            val fixture = RuntimeFixture(this)
            val binding = fixture.startPlayingAt(30.0, 100.0, 40.0)
            fixture.nextBindingFailure = IllegalStateException("private failure")

            binding.callbacks.onError(PlayerErrorDetails(reason = "decoder_failed"))
            runCurrent()

            assertEquals(PlaybackStatus.FAILED, fixture.runtime.snapshot.value.status)
            assertTrue(fixture.bindings.last().disposed)
            assertEquals("Playback could not be prepared", fixture.runtime.snapshot.value.reason)
            val failure =
                fixture.telemetryEvents.single {
                    it["reason"]?.jsonPrimitive?.content == "source_load_failed"
                }
            assertEquals("IllegalStateException", failure.getValue("errorType").jsonPrimitive.content)
        }
}
